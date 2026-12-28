package com.prosperity.soundtrack

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import com.prosperity.soundtrack.data.SoundtrackApi
import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.awt.Font as AwtFont

actual val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
actual val isWebPlatform: Boolean = false

actual fun currentTimeMillis(): Long = System.currentTimeMillis()

actual fun urlEncode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)

actual fun sha256Hex(input: String): String =
    MessageDigest.getInstance("SHA-256").digest(input.toByteArray()).joinToString("") { "%02x".format(it) }

private val authFile: File by lazy {
    File(System.getProperty("user.home"), ".localised-soundtrack/auth.json")
}

actual fun loadSavedAuthPlatform(): Pair<String, String> = try {
    if (!authFile.exists()) "" to ""
    else {
        val obj = SoundtrackApi.json.parseToJsonElement(authFile.readText()).jsonObject
        (obj["token"]?.jsonPrimitive?.content ?: "") to (obj["user"]?.jsonPrimitive?.content ?: "")
    }
} catch (_: Exception) {
    "" to ""
}

actual fun saveAuthPlatform(token: String, user: String) {
    try {
        authFile.parentFile?.mkdirs()
        val obj = buildJsonObject {
            put("token", token)
            put("user", user)
        }
        authFile.writeText(SoundtrackApi.json.encodeToString(obj))
    } catch (_: Exception) {}
}

actual fun clearAuthPlatform() {
    try {
        if (authFile.exists()) authFile.delete()
    } catch (_: Exception) {}
}

actual fun openExternalUrl(url: String) {
    try {
        if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(URI(url))
    } catch (_: Exception) {}
}

actual fun copyTextToClipboard(text: String) {
    try {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    } catch (_: Exception) {}
}

actual fun startOAuthLoginPlatform(oauthWorker: String, onToken: (String) -> Unit) {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val port = server.address.port
    server.createContext("/callback") { ex ->
        val html = """
            <!doctype html><html><body style="font-family:sans-serif;background:#18182a;color:#fff;padding:40px;text-align:center;">
            <h3>Completing GitHub Login...</h3>
            <script>
              const m = location.hash.match(/gh_token=([^&]+)/) || location.search.match(/gh_token=([^&]+)/);
              if (m) {
                fetch('/token?t=' + encodeURIComponent(decodeURIComponent(m[1])))
                  .then(() => { document.body.innerHTML = '<h3>Logged in! You can close this tab and return to Localised Soundtrack.</h3>'; });
              } else {
                document.body.innerHTML = '<h3>No token received. Please try again.</h3>';
              }
            </script></body></html>
        """.trimIndent().toByteArray()
        ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
        ex.sendResponseHeaders(200, html.size.toLong())
        ex.responseBody.use { it.write(html) }
    }
    server.createContext("/token") { ex ->
        val q = ex.requestURI.rawQuery ?: ""
        val tok = q.split("&").firstOrNull { it.startsWith("t=") }?.substringAfter("t=")
            ?.let { URLDecoder.decode(it, StandardCharsets.UTF_8) } ?: ""
        val ok = "OK".toByteArray()
        ex.sendResponseHeaders(200, ok.size.toLong())
        ex.responseBody.use { it.write(ok) }
        if (tok.isNotBlank()) onToken(tok)
        Thread {
            Thread.sleep(1000)
            server.stop(0)
        }.start()
    }
    server.start()
    val redir = URLEncoder.encode("http://127.0.0.1:$port/callback", StandardCharsets.UTF_8)
    openExternalUrl("$oauthWorker/login?redirect=$redir")
}

actual fun createKtorHttpClient(): HttpClient = HttpClient(OkHttp)

actual fun loadDisplayFontFamily(): FontFamily {
    val candidates = listOf(
        File("P:/pan-india-music-db/fonts/Cintarini.ttf"),
        File("../fonts/Cintarini.ttf"),
        File("fonts/Cintarini.ttf"),
    )
    val fontFile = candidates.firstOrNull { it.exists() }
    return if (fontFile != null) {
        try {
            val ge = GraphicsEnvironment.getLocalGraphicsEnvironment()
            ge.registerFont(AwtFont.createFont(AwtFont.TRUETYPE_FONT, fontFile))
        } catch (_: Exception) {}
        FontFamily(Font(fontFile))
    } else {
        FontFamily.Default
    }
}

actual fun loadLocalTextFile(paths: List<String>): String? {
    for (p in paths) {
        val f = File(p)
        if (f.exists()) {
            try { return f.readText() } catch (_: Exception) {}
        }
    }
    return null
}

actual fun registerWebBackHandler(onBack: () -> Boolean): () -> Unit = {}
actual fun pushWebHistoryOverlay() {}
