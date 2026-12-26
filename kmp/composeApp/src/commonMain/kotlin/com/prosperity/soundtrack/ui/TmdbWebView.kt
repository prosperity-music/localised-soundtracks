package com.prosperity.soundtrack.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
expect fun TmdbWebViewPane(
    initialQuery: String,
    visible: Boolean,
    onBackToLocalised: () -> Unit,
    modifier: Modifier = Modifier,
)
