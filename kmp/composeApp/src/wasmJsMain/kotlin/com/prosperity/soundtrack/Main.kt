package com.prosperity.soundtrack

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.prosperity.soundtrack.ui.LocalisedSoundtrackApp
import kotlinx.browser.document

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val body = document.body ?: return
    ComposeViewport(body) {
        LocalisedSoundtrackApp()
    }
}
