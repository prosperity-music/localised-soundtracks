package com.prosperity.soundtrack.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prosperity.soundtrack.openExternalUrl
import com.prosperity.soundtrack.urlEncode

@Composable
actual fun TmdbWebViewPane(
    initialQuery: String,
    visible: Boolean,
    onBackToLocalised: () -> Unit,
    modifier: Modifier,
) {
    val tmdbUrl = "https://www.themoviedb.org/search?query=${urlEncode(initialQuery.trim().ifBlank { "movie" })}"
    LaunchedEffect(visible) {
        if (visible) openExternalUrl(tmdbUrl)
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(AppColors.SurfaceDark)
            .border(1.dp, AppColors.Border, RoundedCornerShape(18.dp))
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("TMDB Search Opened in New Tab", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(tmdbUrl, color = AppColors.Muted, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton(text = "Open TMDB Again", onClick = { openExternalUrl(tmdbUrl) })
            GlassButton(text = "← Localised", onClick = onBackToLocalised)
        }
    }
}
