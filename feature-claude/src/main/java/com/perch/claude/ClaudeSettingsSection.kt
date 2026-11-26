package com.perch.claude

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

/** Settings block owned by this feature; hosted by the app's SettingsScreen. */
@Composable
fun ClaudeSettingsSection() {
    val vm: ClaudeViewModel = hiltViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settingsState.collectAsStateWithLifecycle()
    val connected = settings.connected
    var showLogin by rememberSaveable { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    LaunchedEffect(connected) { if (connected) vm.loadOrgs() }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(statusLine(state, connected), style = MaterialTheme.typography.bodyLarge, color = muted)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Show Claude usage", style = MaterialTheme.typography.bodyLarge)
            Switch(checked = settings.enabled, enabled = connected, onCheckedChange = { vm.setEnabled(it) })
        }

        if (settings.orgs.size > 1) {
            Text("Organization", style = MaterialTheme.typography.titleSmall)
            settings.orgs.forEach { org ->
                Row(
                    Modifier.fillMaxWidth().clickable { vm.selectOrg(org) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = org.uuid == settings.orgUuid, onClick = { vm.selectOrg(org) })
                    Text(listOfNotNull(org.name, org.plan).joinToString(" · "), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }

        PasteKey(onSubmit = vm::connect, reconnect = connected)

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { showLogin = true }) { Text("Sign in with email link") }
            if (connected) TextButton(onClick = { vm.disconnect() }) { Text("Disconnect") }
        }
    }

    if (showLogin) {
        LoginDialog(
            onKey = { key ->
                vm.connect(key)
                showLogin = false
            },
            onDismiss = { showLogin = false },
        )
    }
}

private fun statusLine(state: ClaudeUiState, connected: Boolean): String = when (state) {
    ClaudeUiState.Loading -> "Checking…"
    ClaudeUiState.NotConnected -> if (connected) "Connected. Usage page is turned off." else "Not connected."
    ClaudeUiState.Reconnect -> "Session expired. Paste a new session key or sign in again."
    ClaudeUiState.Unavailable -> "Connected, but claude.ai didn't return usage."
    is ClaudeUiState.Shown -> "Connected" + (state.plan?.let { " · $it" } ?: "") + "."
}

@Composable
private fun PasteKey(onSubmit: (String, (Boolean) -> Unit) -> Unit, reconnect: Boolean) {
    var value by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val submit = {
        onSubmit(value) { ok ->
            error = !ok
            if (ok) value = ""
        }
    }
    Text(
        "Open claude.ai in a desktop browser and sign in. Open DevTools > Application > Cookies > " +
            "https://claude.ai, copy the value of sessionKey and paste it here.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = value,
            onValueChange = { value = it; error = false },
            label = { Text("sessionKey") },
            singleLine = true,
            isError = error,
            supportingText = if (error) ({ Text("Invalid key: it has spaces or non-ASCII characters. Re-copy it.") }) else null,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            modifier = Modifier.weight(1f),
        )
        Button(onClick = submit, enabled = value.isNotBlank()) { Text(if (reconnect) "Replace key" else "Connect") }
    }
}

/**
 * Secondary path: claude.ai login in a WebView, for email-link accounts. Google sign-in is blocked
 * in WebViews. Polls CookieManager for the sessionKey cookie and hands it over once it appears.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LoginDialog(onKey: (String) -> Unit, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) {
        while (true) {
            sessionKeyFrom(CookieManager.getInstance().getCookie(CLAUDE_URL))?.let {
                onKey(it)
                // Don't leave the sessionKey in WebView's plaintext cookie store.
                CookieManager.getInstance().apply { removeAllCookies(null); flush() }
                return@LaunchedEffect
            }
            delay(1_000)
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Google sign-in won't work here. Use your email; if you get a code, enter it here.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                        CookieManager.getInstance().setAcceptCookie(true)
                        loadUrl("$CLAUDE_URL/login")
                    }
                },
                onRelease = { it.destroy() },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private const val CLAUDE_URL = "https://claude.ai"

/** Extracts sessionKey from a "a=1; sessionKey=...; b=2" cookie header string. */
internal fun sessionKeyFrom(cookies: String?): String? = cookies?.split(';')
    ?.map { it.trim() }
    ?.firstOrNull { it.startsWith("sessionKey=") }
    ?.removePrefix("sessionKey=")
    ?.takeIf { it.isNotBlank() }
