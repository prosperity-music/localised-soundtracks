package com.prosperity.soundtrack

import androidx.compose.ui.text.font.FontFamily
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineDispatcher

expect val ioDispatcher: CoroutineDispatcher
expect val isWebPlatform: Boolean

expect fun currentTimeMillis(): Long
expect fun urlEncode(value: String): String
expect fun sha256Hex(input: String): String

expect fun loadSavedAuthPlatform(): Pair<String, String>
expect fun saveAuthPlatform(token: String, user: String)
expect fun clearAuthPlatform()

expect fun openExternalUrl(url: String)
expect fun copyTextToClipboard(text: String)
expect fun startOAuthLoginPlatform(oauthWorker: String, onToken: (String) -> Unit)
expect fun createKtorHttpClient(): HttpClient
expect fun loadDisplayFontFamily(): FontFamily
expect fun loadLocalTextFile(paths: List<String>): String?
expect fun registerWebBackHandler(onBack: () -> Boolean): () -> Unit
expect fun pushWebHistoryOverlay()
