package com.prosperity.soundtrack.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.prosperity.soundtrack.data.SoundtrackApi
import com.prosperity.soundtrack.model.*
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

@Composable
fun AddMovieDialog(
    onClose: () -> Unit,
    onSubmitNewMovie: (title: String, body: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var searchSource by remember { mutableStateOf("saavn") } // "saavn" | "ytm" | "itunes"
    var searchInput by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var searchResults by remember { mutableStateOf<List<SearchAlbumResult>>(emptyList()) }

    var movieName by remember { mutableStateOf("") }
    var yearStr by remember { mutableStateOf("") }
    var musicDir by remember { mutableStateOf("") }
    var langsStr by remember { mutableStateOf("") }
    var phoneUrl by remember { mutableStateOf("") }
    var wideUrl by remember { mutableStateOf("") }
    var fetchedSongs by remember { mutableStateOf<List<FetchedSong>>(emptyList()) }
    var statusMsg by remember { mutableStateOf("Search an album above to auto-fill, or enter details manually.") }

    fun runSearch() {
        val q = searchInput.trim()
        if (q.isBlank() || searching) return
        scope.launch {
            searching = true
            searchError = null
            try {
                searchResults = when (searchSource) {
                    "saavn" -> SoundtrackApi.searchJioSaavnAlbums(q)
                    "ytm" -> SoundtrackApi.searchYtmAlbums(q)
                    else -> SoundtrackApi.searchItunesAlbums(q)
                }
                if (searchResults.isEmpty()) searchError = "No albums found."
            } catch (e: Exception) {
                searchError = "Search failed: ${e.message ?: "error"}"
                searchResults = emptyList()
            } finally {
                searching = false
            }
        }
    }

    fun pickAlbum(item: SearchAlbumResult) {
        scope.launch {
            statusMsg = "Fetching album tracks..."
            try {
                val album = when (item.source) {
                    "saavn" -> SoundtrackApi.getJioSaavnAlbum(item.id)
                    "ytm" -> SoundtrackApi.getYtmAlbum(item.id)
                    else -> SoundtrackApi.getItunesAlbum(item.id)
                }
                movieName = album.title.ifBlank { item.title }
                val yr = album.year ?: item.year
                if (yr != null) yearStr = yr.toString()
                if (album.musicDirector.isNotBlank()) musicDir = album.musicDirector
                val lang = album.language.ifBlank { item.language }
                if (lang.isNotBlank() && langsStr.isBlank()) langsStr = lang
                fetchedSongs = album.songs
                statusMsg = "Auto-filled ${album.songs.size} songs from ${item.source.uppercase()}."
            } catch (e: Exception) {
                statusMsg = "Could not fetch album details: ${e.message ?: "error"}"
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC2080912))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(780.dp)
                .heightIn(max = 740.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(AppColors.SurfaceDark)
                .border(1.dp, AppColors.Border, RoundedCornerShape(24.dp))
                .clickable(enabled = false) {},
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x0AFFFFFF))
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Add New Movie", color = AppColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Direct JioSaavn, YT Music (Albums) & iTunes auto-fill", color = AppColors.Muted, fontSize = 12.5.sp)
                }
                GlassButton(text = "Close", onClick = onClose)
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Auto-Fill Search Box (borderless concentric panel)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x550B0C14))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Auto-Fill Search", color = AppColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SelectableChip("JioSaavn", searchSource == "saavn") { searchSource = "saavn" }
                            SelectableChip("YT Music", searchSource == "ytm") { searchSource = "ytm" }
                            SelectableChip("iTunes", searchSource == "itunes") { searchSource = "itunes" }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DarkInputField(
                            value = searchInput,
                            onValueChange = { searchInput = it },
                            placeholder = "Search movie or soundtrack album...",
                            modifier = Modifier
                                .weight(1f)
                                .onPreviewKeyEvent {
                                    if (it.key == Key.Enter && it.type == KeyEventType.KeyUp) {
                                        runSearch()
                                        true
                                    } else false
                                },
                        )
                        Button(
                            onClick = ::runSearch,
                            enabled = !searching,
                            colors = ButtonDefaults.buttonColors(containerColor = AppColors.Accent2),
                        ) {
                            Text(if (searching) "..." else "Search", color = Color.White, fontSize = 13.sp)
                        }
                    }

                    if (searchError != null) {
                        Text(searchError!!, color = AppColors.DangerText, fontSize = 12.sp)
                    }

                    if (searchResults.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            searchResults.forEach { item ->
                                Column(
                                    modifier = Modifier
                                        .width(138.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(AppColors.Card)
                                        .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(10.dp))
                                        .clickable { pickAlbum(item) }
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (item.image.isNotBlank()) {
                                        AsyncImage(
                                            model = item.image,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(6.dp)),
                                        )
                                    }
                                    Text(item.title, color = AppColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (item.subtitle.isNotBlank()) {
                                        Text(item.subtitle, color = AppColors.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }

                // Movie Fields
                LabeledInput("Movie Name *", movieName, { movieName = it }, "e.g. Coolie")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LabeledInput("Year", yearStr, { yearStr = it }, "2025", Modifier.weight(1f))
                    LabeledInput("Music Director *", musicDir, { musicDir = it }, "e.g. Anirudh Ravichander", Modifier.weight(2f))
                }
                LabeledInput("Languages (comma-separated)", langsStr, { langsStr = it }, "tamil, telugu, hindi, kannada")

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LabeledInput("Phone Cover URL (2:3 TMDB)", phoneUrl, { phoneUrl = it }, "https://image.tmdb.org/t/p/original/...", Modifier.weight(1f))
                    if (phoneUrl.isNotBlank()) {
                        AsyncImage(
                            model = tmdb(phoneUrl, "w342"),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(width = 40.dp, height = 56.dp).clip(RoundedCornerShape(6.dp)),
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LabeledInput("TV Wide URL (16:9 TMDB)", wideUrl, { wideUrl = it }, "https://image.tmdb.org/t/p/original/...", Modifier.weight(1f))
                    if (wideUrl.isNotBlank()) {
                        AsyncImage(
                            model = tmdb(wideUrl, "w500"),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(width = 80.dp, height = 46.dp).clip(RoundedCornerShape(6.dp)),
                        )
                    }
                }

                if (fetchedSongs.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0x4D0B0C14))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "Auto-Filled Songs (${fetchedSongs.size})",
                            color = AppColors.Text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                        fetchedSongs.forEachIndexed { idx, s ->
                            val idTag = listOfNotNull(s.jioSaavnId.ifBlank { null }, s.ytId.ifBlank { null }).joinToString(" · ")
                            Text(
                                "${idx + 1}. ${s.title} — ${s.singers}${if (idTag.isNotBlank()) " [$idTag]" else ""}",
                                color = AppColors.Muted,
                                fontSize = 12.sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x0AFFFFFF))
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(statusMsg, color = AppColors.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                Button(
                    onClick = {
                        val name = movieName.trim()
                        val dir = musicDir.trim()
                        if (name.isBlank() || dir.isBlank()) {
                            statusMsg = "Please enter Movie Name and Music Director."
                            return@Button
                        }
                        val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                        val langs = langsStr.split(",").map { it.trim().lowercase() }.filter { it.isNotBlank() }
                            .ifEmpty { listOf("hindi") }
                        val yr = yearStr.trim().toIntOrNull()
                        val primaryLang = langs.first()
                        val payload = buildJsonObject {
                            put("movie", name)
                            put("movie_slug", slug)
                            if (yr != null) put("year", yr)
                            put("music_director", dir)
                            putJsonArray("languages") { langs.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
                            putJsonObject("artwork") {
                                if (phoneUrl.isNotBlank()) put("phone_cover_url", phoneUrl.trim())
                                if (wideUrl.isNotBlank()) put("tv_wide_url", wideUrl.trim())
                            }
                            if (fetchedSongs.isNotEmpty()) {
                                putJsonArray("songs") {
                                    fetchedSongs.forEach { s ->
                                        val sSlug = s.title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                                        val vLang = s.language.ifBlank { primaryLang }
                                        add(buildJsonObject {
                                            put("slug", sSlug)
                                            put("canonical_title", s.title)
                                            if (s.durationSec > 0) put("approx_duration_sec", s.durationSec)
                                            putJsonObject("versions") {
                                                putJsonObject(vLang) {
                                                    put("title", s.title)
                                                    if (s.jioSaavnId.isNotBlank()) put("id", s.jioSaavnId)
                                                    if (s.ytId.isNotBlank()) put("yt_id", s.ytId)
                                                    if (s.durationSec > 0) put("duration_sec", s.durationSec)
                                                    if (s.singers.isNotBlank()) put("singers", s.singers)
                                                    if (s.coverUrl.isNotBlank()) put("cover_url", s.coverUrl)
                                                }
                                            }
                                        })
                                    }
                                }
                            }
                        }
                        val title = "New Movie: $name${if (yr != null) " ($yr)" else ""}"
                        val body = "### New Movie Request\n\n```json\n${SoundtrackApi.json.encodeToString(payload)}\n```"
                        onSubmitNewMovie(title, body)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.Accent2),
                ) {
                    Text("Submit Movie Request", color = Color.White, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun LabeledInput(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = AppColors.Muted, fontSize = 12.sp)
        DarkInputField(value, onValueChange, placeholder)
    }
}

@Composable
fun DarkInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x660D0E1A))
            .border(1.dp, AppColors.Border, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = AppColors.Muted, fontSize = 12.5.sp, maxLines = 1)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = AppColors.Text, fontSize = 13.sp),
            cursorBrush = SolidColor(AppColors.Accent2),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
