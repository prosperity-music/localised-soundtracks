package com.prosperity.soundtrack

import androidx.compose.ui.text.font.FontFamily
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlin.math.abs

actual val ioDispatcher: CoroutineDispatcher = Dispatchers.Default
actual val isWebPlatform: Boolean = true

@JsFun("() => Date.now()")
private external fun jsDateNow(): Double

actual fun currentTimeMillis(): Long = jsDateNow().toLong()

actual fun urlEncode(value: String): String = encodeURIComponent(value)

@JsFun("(s) => encodeURIComponent(s)")
private external fun encodeURIComponent(s: String): String

@JsFun("(s) => decodeURIComponent(s)")
private external fun decodeURIComponent(s: String): String

// Pure-Kotlin FNV/64-bit hex fingerprint for web integrity tag (no java.security.MessageDigest on Wasm)
actual fun sha256Hex(input: String): String {
    var h1 = -0x340d631b7bdddcdbL
    var h2 = 0x1032547698badcfeL
    for (ch in input) {
        h1 = (h1 xor ch.code.toLong()) * 0x100000001b3L
        h2 = (h2 xor (ch.code.toLong() shl 3)) * -0x61c8864680b583ebL
    }
    return h1.toULong().toString(16).padStart(8, '0').take(8) +
        h2.toULong().toString(16).padStart(8, '0').take(8)
}

actual fun loadSavedAuthPlatform(): Pair<String, String> {
    // Check if returning from OAuth redirect with #gh_token=...
    val hash = window.location.hash
    val m = Regex("gh_token=([^&]+)").find(hash)
    if (m != null) {
        val tok = decodeURIComponent(m.groupValues[1])
        localStorage.setItem("ls_gh_token", tok)
        try {
            window.history.replaceState(null, "", window.location.pathname + window.location.search)
        } catch (_: Exception) {}
        return tok to ""
    }
    val tok = localStorage.getItem("ls_gh_token") ?: ""
    val user = localStorage.getItem("ls_gh_user") ?: ""
    return tok to user
}

actual fun saveAuthPlatform(token: String, user: String) {
    localStorage.setItem("ls_gh_token", token)
    localStorage.setItem("ls_gh_user", user)
}

actual fun clearAuthPlatform() {
    localStorage.removeItem("ls_gh_token")
    localStorage.removeItem("ls_gh_user")
}

actual fun openExternalUrl(url: String) {
    window.open(url, "_blank")
}

@JsFun("(txt) => { try { navigator.clipboard.writeText(txt); } catch(e) {} }")
private external fun jsCopyText(txt: String)

actual fun copyTextToClipboard(text: String) {
    jsCopyText(text)
}

actual fun startOAuthLoginPlatform(oauthWorker: String, onToken: (String) -> Unit) {
    val redir = urlEncode(window.location.href.substringBefore("#"))
    window.location.href = "$oauthWorker/login?redirect=$redir"
}

actual fun createKtorHttpClient(): HttpClient = HttpClient(Js)

actual fun loadDisplayFontFamily(): FontFamily = FontFamily.Default

actual fun loadLocalTextFile(paths: List<String>): String? = null

@JsFun("(cb) => { const h = () => cb(); window.addEventListener('popstate', h); return () => window.removeEventListener('popstate', h); }")
private external fun jsRegisterPopState(cb: () -> Unit): () -> Unit

@JsFun("() => { try { window.history.pushState({ lsOverlay: true }, ''); } catch(e) {} }")
private external fun jsPushOverlayState()

actual fun registerWebBackHandler(onBack: () -> Boolean): () -> Unit {
    return jsRegisterPopState { onBack() }
}

actual fun pushWebHistoryOverlay() {
    jsPushOverlayState()
}
