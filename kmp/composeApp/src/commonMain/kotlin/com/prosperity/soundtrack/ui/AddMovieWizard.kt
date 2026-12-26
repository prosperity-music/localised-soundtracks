package com.prosperity.soundtrack.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.prosperity.soundtrack.data.BeatMatcher
import com.prosperity.soundtrack.data.SongBeatFingerprint
import com.prosperity.soundtrack.data.SoundtrackApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import com.prosperity.soundtrack.model.*
import com.prosperity.soundtrack.sha256Hex
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.abs

private val KNOWN_LANGS = listOf("hindi", "telugu", "tamil", "kannada", "malayalam", "marathi", "bengali", "punjabi", "english")

fun detectLanguageFromTitle(title: String, fallback: String): String {
    val low = title.lowercase()
    KNOWN_LANGS.firstOrNull { low.contains(it) }?.let { return it }
    return fallback.lowercase().ifBlank { "hindi" }
}

private fun isBgmSoundtrackTitle(title: String, source: String): Boolean {
    val low = title.lowercase()
    if (low.contains("background score") || low.contains("original score") || low.contains("bgm") || Regex("\\bost\\b").containsMatchIn(low)) {
        return true
    }
    // On JioSaavn, "(Original Soundtrack)" is a BGM album, whereas YT Music appends "(Original Motion Picture Soundtrack)" to regular song albums
    return source == "saavn" && low.contains("original soundtrack")
}

private fun albumMatchScore(jio: SelectedAlbumEntry, ytm: SelectedAlbumEntry): Int {
    val jioSongs = jio.album.songs
    val ytmSongs = ytm.album.songs
    var score = if (jioSongs.size == ytmSongs.size) 120 else -abs(jioSongs.size - ytmSongs.size) * 18
    if (isBgmSoundtrackTitle(jio.title, jio.source) != isBgmSoundtrackTitle(ytm.title, ytm.source)) {
        score -= 150
    }
    for (js in jioSongs) {
        val jt = js.title.lowercase().replace(Regex("[^a-z0-9]"), "")
        if (jt.isEmpty()) continue
        val matched = ytmSongs.any { ys ->
            val yt = ys.title.lowercase().replace(Regex("[^a-z0-9]"), "")
            val titleHit = yt.isNotEmpty() && (yt.contains(jt.take(6)) || jt.contains(yt.take(6)))
            val durHit = js.durationSec > 0 && ys.durationSec > 0 && abs(js.durationSec - ys.durationSec) <= 4
            titleHit || (durHit && jioSongs.size == ytmSongs.size)
        }
        if (matched) score += 20
    }
    return score
}

private fun computeAlbumPairKeys(selectedAlbums: List<SelectedAlbumEntry>): Map<String, String> {
    val result = LinkedHashMap<String, String>()
    val usedBuckets = HashMap<String, MutableSet<String>>() // pairKey -> set of sources already in bucket
    for (entry in selectedAlbums) {
        val baseLang = entry.language.lowercase().ifBlank { "hindi" }
        val isOst = isBgmSoundtrackTitle(entry.title, entry.source)
        var key = if (isOst) "$baseLang (OST)" else baseLang
        var idx = 2
        while (entry.source in (usedBuckets[key] ?: emptySet())) {
            key = if (isOst) "$baseLang (OST #$idx)" else "$baseLang #$idx"
            idx++
        }
        usedBuckets.getOrPut(key) { HashSet() }.add(entry.source)
        result[entry.id] = key
    }
    return result
}

fun smartAssignAlbumLanguages(selectedAlbums: List<SelectedAlbumEntry>): List<SelectedAlbumEntry> {
    val jioAlbums = selectedAlbums.filter { it.source == "saavn" }
    val ytmAlbums = selectedAlbums.filter { it.source == "ytm" }
    if (jioAlbums.isEmpty() || ytmAlbums.isEmpty()) return selectedAlbums

    val assignedLang = HashMap<String, String>()
    val explicitYtms = ytmAlbums.filter { ytm -> KNOWN_LANGS.any { ytm.title.lowercase().contains(it) } }
    val usedJioIds = HashSet<String>()
    explicitYtms.forEach { ytm ->
        val lang = KNOWN_LANGS.first { ytm.title.lowercase().contains(it) }
        assignedLang[ytm.id] = lang
        jioAlbums.filter { it.language.lowercase() == lang && it.id !in usedJioIds }
            .maxByOrNull { albumMatchScore(it, ytm) }
            ?.let { usedJioIds.add(it.id) }
    }

    // Greedy best-score matching for remaining YT Music albums against JioSaavn albums
    val remainingYtm = ytmAlbums.filter { it.id !in assignedLang }.toMutableList()
    val remainingJio = jioAlbums.filter { it.id !in usedJioIds }.toMutableList()
    while (remainingYtm.isNotEmpty() && remainingJio.isNotEmpty()) {
        var bestPair: Triple<SelectedAlbumEntry, SelectedAlbumEntry, Int>? = null
        for (y in remainingYtm) {
            for (j in remainingJio) {
                val sc = albumMatchScore(j, y)
                if (bestPair == null || sc > bestPair.third) {
                    bestPair = Triple(j, y, sc)
                }
            }
        }
        val (jBest, yBest, _) = bestPair ?: break
        assignedLang[yBest.id] = jBest.language.lowercase().ifBlank { "hindi" }
        remainingYtm.remove(yBest)
        remainingJio.remove(jBest)
    }

    return selectedAlbums.map { sel ->
        val lang = assignedLang[sel.id]
        if (lang != null) sel.copy(language = lang) else sel
    }
}

fun buildAutoSongGroups(selectedAlbums: List<SelectedAlbumEntry>): List<WizardSongGroup> {
    if (selectedAlbums.isEmpty()) return emptyList()
    val pairKeys = computeAlbumPairKeys(selectedAlbums)
    val byLang = selectedAlbums.groupBy { pairKeys[it.id] ?: it.language.lowercase().ifBlank { "hindi" } }
    val slotsPerLang = LinkedHashMap<String, List<WizardSongSlot>>()
    for ((lang, entries) in byLang) {
        val jio = entries.firstOrNull { it.source == "saavn" }?.album?.songs.orEmpty()
        val ytm = entries.firstOrNull { it.source == "ytm" }?.album?.songs.orEmpty()
        if (jio.isNotEmpty() && ytm.isNotEmpty()) {
            val usedYtm = HashSet<Int>()
            val combined = jio.mapIndexed { idx, js ->
                val bestIdx = ytm.indices
                    .filter { it !in usedYtm }
                    .minByOrNull { yi ->
                        val ys = ytm[yi]
                        val durDiff = if (js.durationSec > 0 && ys.durationSec > 0) abs(js.durationSec - ys.durationSec) else 0
                        val jt = js.title.lowercase().replace(Regex("[^a-z0-9]"), "")
                        val yt = ys.title.lowercase().replace(Regex("[^a-z0-9]"), "")
                        val titlePenalty = if (jt.isNotEmpty() && yt.isNotEmpty() && (yt.contains(jt.take(5)) || jt.contains(yt.take(5)))) -20 else 0
                        durDiff * 10 + abs(idx - yi) * 3 + titlePenalty
                    }
                val ys = bestIdx?.let { usedYtm.add(it); ytm[it] }
                WizardSongSlot(jio = js, ytm = ys)
            }.toMutableList()
            // Include any leftover YTM tracks so nothing is hidden
            ytm.indices.filter { it !in usedYtm }.forEach { yi ->
                combined.add(WizardSongSlot(jio = null, ytm = ytm[yi]))
            }
            slotsPerLang[lang] = combined
        } else if (jio.isNotEmpty()) {
            slotsPerLang[lang] = jio.map { WizardSongSlot(jio = it) }
        } else {
            slotsPerLang[lang] = ytm.map { WizardSongSlot(ytm = it) }
        }
    }

    val maxCount = slotsPerLang.values.maxOfOrNull { it.size } ?: 0
    val baseLang = slotsPerLang.maxByOrNull { it.value.size }?.key ?: return emptyList()
    var gid = 1L
    return (0 until maxCount).map { idx ->
        val vers = LinkedHashMap<String, WizardSongSlot>()
        for ((lang, list) in slotsPerLang) {
            list.getOrNull(idx)?.let { vers[lang] = it }
        }
        val baseSlot = vers[baseLang] ?: vers.values.firstOrNull()
        WizardSongGroup(
            id = gid++,
            canonicalTitle = baseSlot?.displayTitle?.ifBlank { null } ?: "Track ${idx + 1}",
            approxDurationSec = baseSlot?.displayDurationSec ?: 0,
            versions = vers,
        )
    }
}

@Composable
fun AddStep1SearchView(
    query: String,
    yearFilter: String,
    selectedAlbums: List<SelectedAlbumEntry>,
    onToggleAlbum: (SearchAlbumResult) -> Unit,
    onRemoveSelected: (String) -> Unit,
    onNext: () -> Unit,
    onCancel: () -> Unit,
) {
    var saavnResults by remember { mutableStateOf<List<SearchAlbumResult>>(emptyList()) }
    var ytmResults by remember { mutableStateOf<List<SearchAlbumResult>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            saavnResults = emptyList()
            ytmResults = emptyList()
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(320)
        loading = true
        errMsg = null
        try {
            val (jioRes, ytmRes) = coroutineScope {
                val jioD = async { runCatching { SoundtrackApi.searchJioSaavnAlbums(q) } }
                val ytmD = async { runCatching { SoundtrackApi.searchYtmAlbums(q) } }
                jioD.await() to ytmD.await()
            }
            saavnResults = jioRes.getOrDefault(emptyList())
            ytmResults = ytmRes.getOrDefault(emptyList())
            val errs = listOfNotNull(
                jioRes.exceptionOrNull()?.let { "JioSaavn: ${it.message ?: "error"}" },
                ytmRes.exceptionOrNull()?.let { "YT Music: ${it.message ?: "error"}" },
            )
            if (errs.isNotEmpty()) {
                errMsg = errs.joinToString(" | ")
            }
        } finally {
            loading = false
        }
    }

    val yrInt = yearFilter.trim().takeIf { it.length == 4 }?.toIntOrNull()
    val filteredSaavn = remember(saavnResults, yrInt) {
        if (yrInt == null) saavnResults else saavnResults.filter { it.year == yrInt }
    }
    val filteredYtm = remember(ytmResults, yrInt) {
        if (yrInt == null) ytmResults else ytmResults.filter { it.year == yrInt }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 96.dp, end = 96.dp, top = 6.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (loading) {
                ShimmerAlbumGrid(modifier = Modifier.fillMaxWidth().heightIn(min = 620.dp))
            }
            if (errMsg != null) {
                Text(errMsg!!, color = AppColors.DangerText, fontSize = 12.5.sp)
            }

            if (!loading && query.isBlank() && selectedAlbums.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0x6618182A), Color(0x441E1B3A))
                            )
                        )
                        .border(1.dp, AppColors.Border, RoundedCornerShape(24.dp))
                        .padding(44.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(AppColors.Accent2, AppColors.Accent))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.LibraryMusic, null, tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                        Text("Pan-India Soundtrack Studio", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Type a movie title in the search bar above (plus optional 4-digit Year) to discover JioSaavn & YT Music albums, auto-pair tracks, and verify beats.",
                            color = AppColors.Muted,
                            fontSize = 13.5.sp,
                        )
                    }
                }
            }

            val combinedResults = remember(filteredSaavn, filteredYtm) { filteredSaavn + filteredYtm }
            if (!loading && combinedResults.isNotEmpty()) {
                AlbumSquareGrid(
                    items = combinedResults,
                    selectedIds = selectedAlbums.map { it.id }.toSet(),
                    onClick = onToggleAlbum,
                )
            }
        }

        if (selectedAlbums.isNotEmpty()) {
            FloatingNextPill(
                selectedAlbums = selectedAlbums,
                onNext = onNext,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 26.dp),
            )
        }
    }
}

@Composable
private fun SourceHeader(title: String, count: Int, dotColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(dotColor))
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(
            text = "$count",
            color = AppColors.Text,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x33FFFFFF))
                .padding(horizontal = 9.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun ShimmerAlbumGrid(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition()
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
    )
    val shimmerBrush = Brush.linearGradient(
        colors = listOf(Color(0x16FFFFFF), Color(0x36FFFFFF), Color(0x16FFFFFF)),
        start = Offset(shift, 0f),
        end = Offset(shift + 320f, 320f),
    )
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val rowCount = (maxHeight / 205.dp).toInt().coerceIn(3, 6)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            repeat(rowCount) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    repeat(7) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0x66141524))
                                .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(14.dp))
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(shimmerBrush),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.78f)
                                    .height(11.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(shimmerBrush),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.48f)
                                    .height(9.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(shimmerBrush),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumSquareGrid(
    items: List<SearchAlbumResult>,
    selectedIds: Set<String>,
    onClick: (SearchAlbumResult) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items.chunked(7).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                rowItems.forEach { item ->
                    val selected = item.id in selectedIds
                    val interaction = remember { MutableInteractionSource() }
                    val hovered by interaction.collectIsHoveredAsState()
                    val scale by animateFloatAsState(
                        targetValue = if (hovered) 1.04f else 1f,
                        animationSpec = tween(160, easing = FastOutSlowInEasing),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer { scaleX = scale; scaleY = scale }
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (selected) Color(0x446C8CFF)
                                else if (hovered) Color(0xCC18182A)
                                else Color(0x88141524)
                            )
                            .border(
                                width = if (selected || hovered) 1.5.dp else 1.dp,
                                color = if (selected) AppColors.Accent2 else if (hovered) Color(0x77FFFFFF) else AppColors.BorderSoft,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .hoverable(interaction)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onClick(item) }
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(AppColors.SurfaceDark),
                        ) {
                            if (item.image.isNotBlank()) {
                                AsyncImage(
                                    model = item.image,
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            if (isBgmSoundtrackTitle(item.title, item.source)) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xDDF59E0B))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text("BGM / OST", color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(AppColors.Accent2)
                                        .border(1.5.dp, Color.White, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                        Text(item.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (item.subtitle.isNotBlank()) {
                            Text(item.subtitle, color = AppColors.Muted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                repeat(7 - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun FloatingNextPill(
    selectedAlbums: List<SelectedAlbumEntry>,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (hovered) 1.04f else 1f, tween(150))
    val shown = selectedAlbums.take(3)
    val hasMore = selectedAlbums.size > 3
    val circleCount = shown.size + (if (hasMore) 1 else 0)
    val boxWidth = (24 + (circleCount - 1).coerceAtLeast(0) * 14).dp

    Row(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xF5141524))
            .border(1.5.dp, AppColors.Accent2, RoundedCornerShape(999.dp))
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onNext)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.width(boxWidth).height(24.dp)) {
            shown.forEachIndexed { idx, sel ->
                Box(
                    modifier = Modifier
                        .offset(x = (idx * 14).dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(AppColors.SurfaceDark)
                        .border(1.5.dp, Color.White, CircleShape),
                ) {
                    if (sel.imageUrl.isNotBlank()) {
                        AsyncImage(
                            model = sel.imageUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            if (hasMore) {
                Box(
                    modifier = Modifier
                        .offset(x = (shown.size * 14).dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(AppColors.Accent2, Color(0xFF8B5CF6))))
                        .border(1.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("...", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text("Next →", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun AddMovieWizardOverlay(
    step: AddWizardStep,
    selectedAlbums: List<SelectedAlbumEntry>,
    onUpdateAlbums: (List<SelectedAlbumEntry>) -> Unit,
    onStepChange: (AddWizardStep) -> Unit,
    onClose: () -> Unit,
    onSubmitIssue: (title: String, body: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var songGroups by remember(selectedAlbums.size) { mutableStateOf(buildAutoSongGroups(selectedAlbums)) }
    var beatResults by remember { mutableStateOf<Map<String, BeatMatchResult>>(emptyMap()) }
    var beatRunning by remember { mutableStateOf(false) }
    var playingKey by remember { mutableStateOf<String?>(null) }
    var loadingPlayKey by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { BeatMatcher.stopPlayback() }
    }

    var movieName by remember(selectedAlbums) { mutableStateOf(selectedAlbums.firstOrNull()?.title ?: "") }
    var yearStr by remember(selectedAlbums) { mutableStateOf(selectedAlbums.firstOrNull()?.year?.toString() ?: "") }
    var musicDir by remember(selectedAlbums) {
        mutableStateOf(selectedAlbums.firstOrNull { it.album.musicDirector.isNotBlank() }?.album?.musicDirector ?: "")
    }
    var phoneUrl by remember { mutableStateOf("") }
    var wideUrl by remember { mutableStateOf("") }
    var tvPosition by remember { mutableStateOf("center") }
    var alignStatusMsg by remember { mutableStateOf<String?>(null) }
    var showTmdbWebView by remember { mutableStateOf(false) }
    var hasOpenedTmdb by remember { mutableStateOf(false) }

    fun runBeatCheck(targetGroupId: Long? = null, isRetry: Boolean = false, allowAutoAlign: Boolean = true) {
        if (beatRunning) return
        scope.launch {
            beatRunning = true
            val nextMap = beatResults.toMutableMap()
            val groupsToCheck = if (targetGroupId != null) songGroups.filter { it.id == targetGroupId } else songGroups
            data class BeatTask(val group: WizardSongGroup, val refLang: String, val refSong: FetchedSong, val lang: String, val tgtSong: FetchedSong, val attempt: Int, val key: String)
            val tasks = mutableListOf<BeatTask>()
            for (g in groupsToCheck) {
                val refLang = g.versions.keys.firstOrNull() ?: continue
                val refSong = g.versions[refLang]?.toFetchedSong() ?: continue
                for ((lang, slot) in g.versions) {
                    val tgtSong = slot.toFetchedSong() ?: continue
                    val key = "${g.id}_$lang"
                    val prevAttempt = nextMap[key]?.attempt ?: 0
                    val attempt = if (isRetry && nextMap[key]?.status == BeatMatchStatus.FAILED) prevAttempt + 1 else 0
                    if (isRetry && nextMap[key]?.status == BeatMatchStatus.APPROVED) continue
                    if (lang == refLang) {
                        val hook = ((refSong.durationSec.takeIf { it > 0 } ?: 120) * 0.42f).toInt().coerceAtLeast(15)
                        nextMap[key] = BeatMatchResult(g.id, lang, refLang, 100, BeatMatchStatus.APPROVED, attempt, "Reference track", hook, hook)
                    } else {
                        nextMap[key] = BeatMatchResult(g.id, lang, refLang, 0, BeatMatchStatus.RUNNING, attempt, "Analyzing 3×10s beats...")
                        tasks.add(BeatTask(g, refLang, refSong, lang, tgtSong, attempt, key))
                    }
                }
            }
            beatResults = nextMap.toMap()

            // Run up to 2 beat comparisons in parallel (max ~6 concurrent ffmpeg processes) so network is not saturated
            val sem = Semaphore(2)
            coroutineScope {
                tasks.map { t ->
                    async {
                        val res = sem.withPermit {
                            BeatMatcher.compareSongs(t.group.id, t.refLang, t.refSong, t.lang, t.tgtSong, t.attempt)
                        }
                        nextMap[t.key] = res
                        beatResults = nextMap.toMap()
                    }
                }.awaitAll()
            }

            // Automatically align any failed tracks across groups by beat fingerprint, then run safety re-check
            val hasFailed = nextMap.values.any { it.status == BeatMatchStatus.FAILED }
            if (allowAutoAlign && hasFailed && targetGroupId == null) {
                alignStatusMsg = "Matching saved beat fingerprints across groups..."
                val mutGroups = songGroups.map { it.copy(versions = it.versions.toMutableMap()) }.toMutableList()
                val refFps = HashMap<Long, Pair<FetchedSong, SongBeatFingerprint>>()
                for (g in mutGroups) {
                    val refLang = g.versions.keys.firstOrNull() ?: continue
                    val refSong = g.versions[refLang]?.toFetchedSong() ?: continue
                    BeatMatcher.getOrExtractFingerprint(refSong, 0)?.let { fp ->
                        refFps[g.id] = refSong to fp
                    }
                }

                var movedCount = 0
                val allLangs = mutGroups.flatMap { it.versions.keys }.distinct()
                for (lang in allLangs) {
                    val failedIndices = mutGroups.indices.filter { idx ->
                        val g = mutGroups[idx]
                        val refLang = g.versions.keys.firstOrNull()
                        lang != refLang && g.versions[lang] != null && nextMap["${g.id}_$lang"]?.status == BeatMatchStatus.FAILED
                    }
                    for (srcIdx in failedIndices) {
                        val srcGroup = mutGroups[srcIdx]
                        val srcSlot = srcGroup.versions[lang] ?: continue
                        val srcSong = srcSlot.toFetchedSong() ?: continue
                        val srcFp = BeatMatcher.getOrExtractFingerprint(srcSong, 0) ?: continue

                        var bestTargetIdx = -1
                        var bestScore = 64
                        for (dstIdx in mutGroups.indices) {
                            if (dstIdx == srcIdx) continue
                            val dstGroup = mutGroups[dstIdx]
                            val dstRefLang = dstGroup.versions.keys.firstOrNull() ?: continue
                            if (lang == dstRefLang) continue
                            val dstExistingStatus = nextMap["${dstGroup.id}_$lang"]?.status
                            if (dstGroup.versions[lang] != null && dstExistingStatus == BeatMatchStatus.APPROVED) continue
                            val (refSong, refFp) = refFps[dstGroup.id] ?: continue
                            val (pct, _, _) = BeatMatcher.scoreFingerprints(refFp, srcFp, refSong.durationSec, srcSong.durationSec)
                            if (pct > bestScore) {
                                bestScore = pct
                                bestTargetIdx = dstIdx
                            }
                        }

                        if (bestTargetIdx >= 0) {
                            val dstGroup = mutGroups[bestTargetIdx]
                            val srcVers = srcGroup.versions.toMutableMap()
                            val dstVers = dstGroup.versions.toMutableMap()
                            val swappedSlot = dstVers[lang]
                            dstVers[lang] = srcSlot
                            if (swappedSlot != null) srcVers[lang] = swappedSlot else srcVers.remove(lang)
                            mutGroups[srcIdx] = srcGroup.copy(versions = srcVers)
                            mutGroups[bestTargetIdx] = dstGroup.copy(versions = dstVers)
                            movedCount++
                        }
                    }
                }

                if (movedCount > 0) {
                    songGroups = mutGroups
                    alignStatusMsg = "✦ Auto-aligned $movedCount song(s) by beat fingerprint · Safety re-check complete"
                    beatResults = emptyMap()
                    beatRunning = false
                    runBeatCheck(allowAutoAlign = false)
                    return@launch
                } else {
                    alignStatusMsg = null
                }
            }
            beatRunning = false
        }
    }

    LaunchedEffect(step) {
        if (step == AddWizardStep.BEAT_CHECK && beatResults.isEmpty()) {
            runBeatCheck()
        }
    }

    MeshBackground(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xD40A0B16))) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 44.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // Top Studio Stepper Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassButton(
                        text = "← Back",
                        onClick = {
                            BeatMatcher.stopPlayback()
                            when (step) {
                                AddWizardStep.ARRANGE -> onStepChange(AddWizardStep.SEARCH)
                                AddWizardStep.BEAT_CHECK -> onStepChange(AddWizardStep.ARRANGE)
                                AddWizardStep.ARTWORK -> onStepChange(AddWizardStep.BEAT_CHECK)
                                AddWizardStep.SEARCH -> onClose()
                            }
                        },
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xAA141524))
                            .border(1.dp, AppColors.Border, RoundedCornerShape(999.dp))
                            .padding(5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StepPill("1. Albums", step == AddWizardStep.SEARCH, done = step != AddWizardStep.SEARCH)
                        StepPill("2. Arrange", step == AddWizardStep.ARRANGE, done = step == AddWizardStep.BEAT_CHECK || step == AddWizardStep.ARTWORK)
                        StepPill("3. Beat Lab", step == AddWizardStep.BEAT_CHECK, done = step == AddWizardStep.ARTWORK)
                        StepPill("4. Cinema Preview", step == AddWizardStep.ARTWORK, done = false)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (step == AddWizardStep.ARTWORK) {
                            GlassButton(
                                text = if (showTmdbWebView) "← Localised" else "TMDB",
                                onClick = {
                                    hasOpenedTmdb = true
                                    showTmdbWebView = !showTmdbWebView
                                },
                            )
                        }
                        GlassButton(text = "✕ Close", onClick = { BeatMatcher.stopPlayback(); onClose() })
                    }
                }

                when (step) {
                    AddWizardStep.ARRANGE -> {
                        var focusedLang by remember { mutableStateOf<String?>(null) }
                        var arrangePlayingKey by remember { mutableStateOf<String?>(null) }
                        var arrangeLoadingKey by remember { mutableStateOf<String?>(null) }
                        var arrangePlayError by remember { mutableStateOf<String?>(null) }
                        val langPairs = remember(selectedAlbums) {
                            val keys = computeAlbumPairKeys(selectedAlbums)
                            selectedAlbums.groupBy { keys[it.id] ?: it.language.lowercase().ifBlank { "hindi" } }
                        }
                        LaunchedEffect(songGroups) {
                            val ytIds = songGroups.flatMap { g -> g.versions.values.mapNotNull { it.ytm?.ytId?.takeIf(String::isNotBlank) } }
                            if (ytIds.isNotEmpty()) BeatMatcher.prefetchYtUrls(ytIds.take(12))
                        }

                        Column(
                            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Language Album Pairs (${langPairs.size})", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                if (arrangePlayError != null) {
                                    Text("⚠ $arrangePlayError", color = AppColors.DangerText, fontSize = 12.sp)
                                } else if (focusedLang != null) {
                                    GlassButton(text = "Highlighting: ${focusedLang!!.uppercase()} (Clear)") { focusedLang = null }
                                } else {
                                    Text("Click any pair to highlight its songs below", color = AppColors.Muted, fontSize = 12.sp)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                langPairs.forEach { (lang, entries) ->
                                    val jio = entries.firstOrNull { it.source == "saavn" }
                                    val ytm = entries.firstOrNull { it.source == "ytm" }
                                    val isFocused = focusedLang == lang
                                    val isComplete = jio != null && ytm != null

                                    Column(
                                        modifier = Modifier
                                            .width(340.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(if (isFocused) Color(0x446C8CFF) else Color(0xAA141524))
                                            .border(
                                                width = if (isFocused) 1.8.dp else 1.dp,
                                                color = if (isFocused) AppColors.Accent2 else if (isComplete) Color(0x4422C55E) else Color(0x55F59E0B),
                                                shape = RoundedCornerShape(16.dp),
                                            )
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable { focusedLang = if (isFocused) null else lang }
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(lang.uppercase(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = if (isComplete) "✓ Paired (JioSaavn + YTM)" else if (jio == null) "⚠ JioSaavn Missing" else "⚠ YT Music Missing",
                                                color = if (isComplete) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            // JioSaavn Half
                                            PairSlotBox(
                                                label = "JioSaavn",
                                                entry = jio,
                                                availableOtherEntries = selectedAlbums.filter { it.source == "saavn" && it.id != jio?.id },
                                                onMoveToLang = { targetLang ->
                                                    jio?.let { cur ->
                                                        val mut = selectedAlbums.map { if (it.id == cur.id) it.copy(language = targetLang) else it }
                                                        onUpdateAlbums(mut)
                                                        songGroups = buildAutoSongGroups(mut)
                                                    }
                                                },
                                                onPullEntry = { chosen ->
                                                    val mut = selectedAlbums.map { if (it.id == chosen.id) it.copy(language = lang) else it }
                                                    onUpdateAlbums(mut)
                                                    songGroups = buildAutoSongGroups(mut)
                                                },
                                                onGoToSearch = {
                                                    BeatMatcher.stopPlayback()
                                                    onStepChange(AddWizardStep.SEARCH)
                                                },
                                                onRemove = {
                                                    jio?.let { rem ->
                                                        val mut = selectedAlbums.filterNot { it.id == rem.id }
                                                        onUpdateAlbums(mut)
                                                        songGroups = buildAutoSongGroups(mut)
                                                    }
                                                },
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text("↔", color = AppColors.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                            // YT Music Half
                                            PairSlotBox(
                                                label = "YT Music",
                                                entry = ytm,
                                                availableOtherEntries = selectedAlbums.filter { it.source == "ytm" && it.id != ytm?.id },
                                                onMoveToLang = { targetLang ->
                                                    ytm?.let { cur ->
                                                        val mut = selectedAlbums.map { if (it.id == cur.id) it.copy(language = targetLang) else it }
                                                        onUpdateAlbums(mut)
                                                        songGroups = buildAutoSongGroups(mut)
                                                    }
                                                },
                                                onPullEntry = { chosen ->
                                                    val mut = selectedAlbums.map { if (it.id == chosen.id) it.copy(language = lang) else it }
                                                    onUpdateAlbums(mut)
                                                    songGroups = buildAutoSongGroups(mut)
                                                },
                                                onGoToSearch = {
                                                    BeatMatcher.stopPlayback()
                                                    onStepChange(AddWizardStep.SEARCH)
                                                },
                                                onRemove = {
                                                    ytm?.let { rem ->
                                                        val mut = selectedAlbums.filterNot { it.id == rem.id }
                                                        onUpdateAlbums(mut)
                                                        songGroups = buildAutoSongGroups(mut)
                                                    }
                                                },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }

                                        // Re-assign language for this pair
                                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            KNOWN_LANGS.take(7).forEach { l ->
                                                SelectableChip(l, lang == l) {
                                                    val mut = selectedAlbums.map { sel ->
                                                        if (sel.language.lowercase().ifBlank { "hindi" } == lang) sel.copy(language = l) else sel
                                                    }
                                                    onUpdateAlbums(mut)
                                                    songGroups = buildAutoSongGroups(mut)
                                                    if (focusedLang == lang) focusedLang = l
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Text("Auto-Grouped Songs (${songGroups.size})", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            val orderedLangs = remember(langPairs, songGroups) {
                                (langPairs.keys + songGroups.flatMap { g -> g.versions.keys.map { it.substringBefore("#") } }).distinct()
                            }
                            songGroups.forEachIndexed { gIdx, g ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color(0xAA141524))
                                        .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(18.dp))
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Brush.linearGradient(listOf(AppColors.Accent2, Color(0xFF8B5CF6))))
                                                .padding(horizontal = 9.dp, vertical = 3.dp),
                                        ) {
                                            Text("${(gIdx + 1).toString().padStart(2, '0')}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Text(g.canonicalTitle, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                                        if (g.approxDurationSec > 0) {
                                            Text(fmtDur(g.approxDurationSec), color = AppColors.Muted, fontSize = 12.5.sp)
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        orderedLangs.forEach { lang ->
                                            val matchingEntries = g.versions.entries.filter { it.key.substringBefore("#") == lang }
                                            val tileHighlighted = focusedLang == lang
                                            val tileAlpha = if (focusedLang == null || tileHighlighted) 1f else 0.45f
                                            if (matchingEntries.isEmpty() || matchingEntries.all { it.value.jio == null && it.value.ytm == null }) {
                                                var addMenuOpen by remember(g.id, lang) { mutableStateOf(false) }
                                                Box(
                                                    modifier = Modifier
                                                        .width(235.dp)
                                                        .alpha(tileAlpha)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(Color(0x28F59E0B))
                                                        .border(1.dp, Color(0x66F59E0B), RoundedCornerShape(12.dp))
                                                        .padding(10.dp),
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Column {
                                                            Text(lang.uppercase(), color = Color(0xFFFBBF24), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                                            Text("Missing track", color = Color(0xFFFBBF24), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                        }
                                                        Box(
                                                            modifier = Modifier
                                                                .size(26.dp)
                                                                .clip(CircleShape)
                                                                .background(Color(0x33F59E0B))
                                                                .border(1.dp, Color(0x99F59E0B), CircleShape)
                                                                .pointerHoverIcon(PointerIcon.Hand)
                                                                .clickable { addMenuOpen = true },
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            Text("+", color = Color(0xFFFBBF24), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                    DropdownMenu(
                                                        expanded = addMenuOpen,
                                                        onDismissRequest = { addMenuOpen = false },
                                                        modifier = Modifier.background(Color(0xFF141524)),
                                                    ) {
                                                        val candidates = songGroups.withIndex().flatMap { (srcIdx, srcGroup) ->
                                                            if (srcIdx == gIdx) emptyList()
                                                            else srcGroup.versions.entries
                                                                .filter { it.key.substringBefore("#") == lang }
                                                                .map { Triple(srcIdx, srcGroup, it) }
                                                        }
                                                        if (candidates.isEmpty()) {
                                                            DropdownMenuItem(
                                                                text = { Text("No ${lang.uppercase()} tracks in other groups", color = AppColors.Muted, fontSize = 12.sp) },
                                                                onClick = { addMenuOpen = false },
                                                            )
                                                        } else {
                                                            candidates.forEach { (srcIdx, srcGroup, srcEntry) ->
                                                                val srcKey = srcEntry.key
                                                                val srcSlot = srcEntry.value
                                                                DropdownMenuItem(
                                                                    text = { Text("Pull #${srcIdx + 1}: ${srcSlot.displayTitle}", color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                                    onClick = {
                                                                        addMenuOpen = false
                                                                        val mut = songGroups.toMutableList()
                                                                        val srcVers = srcGroup.versions.toMutableMap().apply { remove(srcKey) }
                                                                        val dstVers = g.versions.toMutableMap().apply { put(lang, srcSlot) }
                                                                        mut[srcIdx] = srcGroup.copy(versions = srcVers)
                                                                        mut[gIdx] = g.copy(versions = dstVers)
                                                                        songGroups = mut.filter { it.versions.isNotEmpty() }
                                                                    },
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            } else {
                                                matchingEntries.forEach { (verKey, slot) ->
                                                var moveMenuOpen by remember(g.id, verKey) { mutableStateOf(false) }
                                                Column(
                                                    modifier = Modifier
                                                        .width(265.dp)
                                                        .alpha(tileAlpha)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(if (tileHighlighted) Color(0x446C8CFF) else Color(0x660A0B16))
                                                        .border(
                                                            width = if (tileHighlighted) 1.6.dp else 1.dp,
                                                            color = if (tileHighlighted) AppColors.Accent2 else AppColors.BorderSoft,
                                                            shape = RoundedCornerShape(12.dp),
                                                        )
                                                        .padding(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Text(
                                                            if (verKey.contains("#")) "${lang.uppercase()} #${verKey.substringAfter("#")}" else lang.uppercase(),
                                                            color = AppColors.Accent2,
                                                            fontSize = 10.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                        )
                                                        Box {
                                                            Box(
                                                                modifier = Modifier
                                                                    .clip(RoundedCornerShape(6.dp))
                                                                    .background(Color(0x22FFFFFF))
                                                                    .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(6.dp))
                                                                    .pointerHoverIcon(PointerIcon.Hand)
                                                                    .clickable { moveMenuOpen = true }
                                                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                                            ) {
                                                                Text("⇄ Move", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                                            }
                                                            DropdownMenu(
                                                                expanded = moveMenuOpen,
                                                                onDismissRequest = { moveMenuOpen = false },
                                                                modifier = Modifier.background(Color(0xFF141524)),
                                                            ) {
                                                                songGroups.forEachIndexed { targetIdx, targetGroup ->
                                                                    if (targetIdx != gIdx) {
                                                                        DropdownMenuItem(
                                                                            text = {
                                                                                Text("→ #${targetIdx + 1} ${targetGroup.canonicalTitle}", color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                                            },
                                                                            onClick = {
                                                                                moveMenuOpen = false
                                                                                val mut = songGroups.toMutableList()
                                                                                val curVers = g.versions.toMutableMap()
                                                                                val dstVers = targetGroup.versions.toMutableMap()
                                                                                curVers.remove(verKey)
                                                                                var newKey = lang
                                                                                var suffix = 2
                                                                                while (newKey in dstVers) {
                                                                                    newKey = "${lang}#$suffix"
                                                                                    suffix++
                                                                                }
                                                                                dstVers[newKey] = slot
                                                                                mut[gIdx] = g.copy(versions = curVers)
                                                                                mut[targetIdx] = targetGroup.copy(versions = dstVers)
                                                                                songGroups = mut.filter { it.versions.isNotEmpty() }
                                                                            },
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                    listOf("JIO" to slot.jio, "YTM" to slot.ytm).forEach { (srcTag, track) ->
                                                        if (track != null) {
                                                            val playKey = "${g.id}_${verKey}_$srcTag"
                                                            val isThisPlaying = arrangePlayingKey == playKey
                                                            val isThisLoading = arrangeLoadingKey == playKey
                                                            val hookSec = ((track.durationSec.takeIf { it > 0 } ?: g.approxDurationSec.takeIf { it > 0 } ?: 120) * 0.42f).toInt().coerceAtLeast(15)
                                                            Row(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .clip(RoundedCornerShape(8.dp))
                                                                    .background(if (isThisPlaying) Color(0x336C8CFF) else Color(0x44000000))
                                                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                            ) {
                                                                Text(
                                                                    srcTag,
                                                                    color = if (srcTag == "JIO") Color(0xFF34D399) else Color(0xFFF87171),
                                                                    fontSize = 9.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                )
                                                                Column(modifier = Modifier.weight(1f)) {
                                                                    Text(track.title, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                                    Text(fmtDur(track.durationSec), color = AppColors.Muted, fontSize = 10.sp)
                                                                }
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(24.dp)
                                                                        .clip(CircleShape)
                                                                        .background(if (isThisPlaying) AppColors.Accent2 else Color(0x28FFFFFF))
                                                                        .pointerHoverIcon(PointerIcon.Hand)
                                                                        .clickable {
                                                                            if (isThisPlaying || isThisLoading) {
                                                                                BeatMatcher.stopPlayback()
                                                                                arrangePlayingKey = null
                                                                                arrangeLoadingKey = null
                                                                            } else {
                                                                                BeatMatcher.playHook(track, hookSec) { loading, playing, err ->
                                                                                    arrangeLoadingKey = if (loading) playKey else null
                                                                                    arrangePlayingKey = if (playing) playKey else null
                                                                                    if (err != null) {
                                                                                        arrangeLoadingKey = null
                                                                                        arrangePlayingKey = null
                                                                                        arrangePlayError = err
                                                                                    } else if (playing) {
                                                                                        arrangePlayError = null
                                                                                    }
                                                                                }
                                                                            }
                                                                        },
                                                                    contentAlignment = Alignment.Center,
                                                                ) {
                                                                    if (isThisLoading) {
                                                                        CircularProgressIndicator(
                                                                            modifier = Modifier.size(13.dp),
                                                                            strokeWidth = 2.dp,
                                                                            color = Color.White,
                                                                        )
                                                                    } else {
                                                                        Icon(
                                                                            imageVector = if (isThisPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                                                            contentDescription = null,
                                                                            tint = Color.White,
                                                                            modifier = Modifier.size(14.dp),
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        } else {
                                                            Text("$srcTag: Missing", color = Color(0xFFFBBF24), fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                                                        }
                                                    }
                                                }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Button(
                                onClick = {
                                    beatResults = emptyMap()
                                    onStepChange(AddWizardStep.BEAT_CHECK)
                                },
                                enabled = songGroups.isNotEmpty(),
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Accent2),
                            ) {
                                Text("Next: Beat Lab →", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    AddWizardStep.BEAT_CHECK -> {
                        val allEntries = songGroups.flatMap { g -> g.versions.keys.map { l -> "${g.id}_$l" } }
                        val approvedCount = allEntries.count { beatResults[it]?.status == BeatMatchStatus.APPROVED }
                        val allApproved = allEntries.isNotEmpty() && approvedCount == allEntries.size
                        val anyFailed = allEntries.any { beatResults[it]?.status == BeatMatchStatus.FAILED }

                        Column(
                            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xAA141524))
                                    .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(16.dp))
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Beat Lab · Hookstep Audio Verification", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                    Text("Vocal-suppressed 3 × 10s sliding correlation · $approvedCount / ${allEntries.size} Approved", color = AppColors.Muted, fontSize = 12.5.sp)
                                    if (alignStatusMsg != null) {
                                        Text(alignStatusMsg!!, color = Color(0xFF4ADE80), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                                if (anyFailed && !beatRunning) {
                                    Button(
                                        onClick = { runBeatCheck(isRetry = true, allowAutoAlign = true) },
                                        shape = RoundedCornerShape(999.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Accent),
                                    ) {
                                        Text("↻ Retry New 3 Segments", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            LinearProgressIndicator(
                                progress = { if (allEntries.isEmpty()) 0f else approvedCount.toFloat() / allEntries.size },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                                color = if (allApproved) Color(0xFF22C55E) else AppColors.Accent2,
                                trackColor = Color(0x22FFFFFF),
                            )

                            songGroups.forEachIndexed { idx, g ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color(0xAA141524))
                                        .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(18.dp))
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text("${(idx + 1).toString().padStart(2, '0')} · ${g.canonicalTitle}", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                                    g.versions.forEach { (lang, slot) ->
                                        val s = slot.toFetchedSong() ?: return@forEach
                                        val r = beatResults["${g.id}_$lang"]
                                        val badgeColor = when (r?.status) {
                                            BeatMatchStatus.APPROVED -> Color(0xFF22C55E)
                                            BeatMatchStatus.FAILED -> Color(0xFFEF4444)
                                            BeatMatchStatus.RUNNING -> AppColors.Accent2
                                            else -> AppColors.Muted
                                        }
                                        val pctAnim by animateFloatAsState(
                                            targetValue = (r?.matchPercent ?: 0) / 100f,
                                            animationSpec = tween(420, easing = FastOutSlowInEasing),
                                        )
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0x660A0B16))
                                                .border(1.dp, badgeColor.copy(alpha = 0.38f), RoundedCornerShape(12.dp))
                                                .padding(horizontal = 14.dp, vertical = 11.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text("${lang.uppercase()} — ${s.title}", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                                    Text(r?.detail ?: "Waiting...", color = AppColors.Muted, fontSize = 11.5.sp)
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    val playKey = "${g.id}_$lang"
                                                    val isThisPlaying = playingKey == playKey
                                                    val isThisLoading = loadingPlayKey == playKey
                                                    val defaultHook = ((s.durationSec.takeIf { it > 0 } ?: g.approxDurationSec.takeIf { it > 0 } ?: 120) * 0.42f).toInt().coerceAtLeast(15)
                                                    val refRes = beatResults.values.firstOrNull { it.groupId == g.id && it.hookStartSec > 0 && it.lang != it.referenceLang }
                                                    val hookSec = when {
                                                        r != null && r.lang != r.referenceLang && r.targetHookStartSec > 0 -> r.targetHookStartSec
                                                        refRes != null -> refRes.hookStartSec
                                                        r != null && r.hookStartSec > 0 -> r.hookStartSec
                                                        else -> defaultHook
                                                    }
                                                    Row(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(if (isThisPlaying) Color(0x446C8CFF) else Color(0x28FFFFFF))
                                                            .border(1.dp, if (isThisPlaying) AppColors.Accent2 else AppColors.BorderSoft, RoundedCornerShape(999.dp))
                                                            .pointerHoverIcon(PointerIcon.Hand)
                                                            .clickable {
                                                                if (isThisPlaying || isThisLoading) {
                                                                    BeatMatcher.stopPlayback()
                                                                    playingKey = null
                                                                    loadingPlayKey = null
                                                                } else {
                                                                    BeatMatcher.playHook(s, hookSec) { loading, playing, err ->
                                                                        loadingPlayKey = if (loading) playKey else null
                                                                        playingKey = if (playing) playKey else null
                                                                        if (err != null) {
                                                                            loadingPlayKey = null
                                                                            playingKey = null
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                            .padding(horizontal = 12.dp, vertical = 5.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = if (isThisPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                                            contentDescription = "Play Hook",
                                                            tint = if (isThisPlaying) AppColors.Accent2 else Color.White,
                                                            modifier = Modifier.size(15.dp),
                                                        )
                                                        Text(
                                                            text = when {
                                                                isThisLoading -> "Loading..."
                                                                isThisPlaying -> "Playing @${fmtDur(hookSec)}"
                                                                else -> "Hook @${fmtDur(hookSec)}"
                                                            },
                                                            color = Color.White,
                                                            fontSize = 11.5.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                        )
                                                    }

                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(badgeColor.copy(alpha = 0.18f))
                                                            .border(1.dp, badgeColor.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                                            .padding(horizontal = 12.dp, vertical = 5.dp),
                                                    ) {
                                                        Text(
                                                            text = when (r?.status) {
                                                                BeatMatchStatus.APPROVED -> "✓ Approved · ${r.matchPercent}%"
                                                                BeatMatchStatus.FAILED -> "✕ Fail · ${r.matchPercent}%"
                                                                BeatMatchStatus.RUNNING -> "Checking..."
                                                                else -> "Pending"
                                                            },
                                                            color = badgeColor,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                        )
                                                    }
                                                }
                                            }
                                            LinearProgressIndicator(
                                                progress = { pctAnim },
                                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)),
                                                color = badgeColor,
                                                trackColor = Color(0x22FFFFFF),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Button(
                                onClick = { BeatMatcher.stopPlayback(); onStepChange(AddWizardStep.ARTWORK) },
                                enabled = allApproved && !beatRunning,
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.Accent2,
                                    disabledContainerColor = Color(0x33FFFFFF),
                                ),
                            ) {
                                Text("Next: Cinema Preview →", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    AddWizardStep.ARTWORK -> {
                        val slug = movieName.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "movie" }
                        val yr = yearStr.trim().toIntOrNull()
                        val langs = remember(songGroups) { songGroups.flatMap { g -> g.versions.keys.map { it.substringBefore("#") } }.distinct() }
                        val draftMovie = remember(songGroups) {
                            MovieEntry(
                                movie = movieName.ifBlank { "New Movie" },
                                year = yr ?: 0,
                                musicDirector = musicDir,
                                movieSlug = slug,
                                languages = langs,
                                artwork = Artwork(
                                    phoneCoverUrl = phoneUrl,
                                    tvWideUrl = wideUrl,
                                    tvPosition = tvPosition,
                                ),
                                songs = songGroups.map { g ->
                                    val sSlug = g.canonicalTitle.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                                    val verMap = LinkedHashMap<String, SongVersion>()
                                    g.versions.forEach { (k, slot) ->
                                        val l = k.substringBefore("#")
                                        val v = slot.toFetchedSong() ?: return@forEach
                                        verMap[l] = SongVersion(
                                            title = v.title,
                                            id = v.jioSaavnId,
                                            ytId = v.ytId,
                                            durationSec = v.durationSec,
                                            singers = v.singers,
                                            coverUrl = v.coverUrl,
                                        )
                                    }
                                    SongEntry(
                                        canonicalTitle = g.canonicalTitle,
                                        approxDurationSec = g.approxDurationSec,
                                        slug = sSlug,
                                        versions = verMap,
                                    )
                                },
                            )
                        }
                        var artworkWarn by remember { mutableStateOf<String?>(null) }

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(if (showTmdbWebView) 0f else 1f),
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .width(300.dp)
                                        .verticalScroll(rememberScrollState())
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Color(0xAA141524))
                                        .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(20.dp))
                                        .padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text("Movie Details", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0x550A0B16))
                                            .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(12.dp))
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text("MOVIE", color = AppColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        Text(movieName.ifBlank { "—" }, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text("YEAR", color = AppColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        Text(yearStr.ifBlank { "—" }, color = Color.White, fontSize = 13.5.sp)
                                        Text("MUSIC DIRECTOR", color = AppColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        Text(musicDir.ifBlank { "—" }, color = Color.White, fontSize = 13.5.sp)
                                    }
                                    Text("✓ ${songGroups.size} Beat-Verified Songs", color = Color(0xFF4ADE80), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    if (artworkWarn != null) {
                                        Text("⚠ $artworkWarn", color = AppColors.DangerText, fontSize = 12.sp)
                                    }
                                }

                                EditArtworkDialog(
                                    movie = draftMovie,
                                    initialLang = langs.firstOrNull(),
                                    onClose = {},
                                    onPreviewLocal = {},
                                    onCopyJson = {},
                                    onSubmitGithub = { _, _, updated ->
                                        val hasPhone = !updated.artwork?.phoneCoverUrl.isNullOrBlank() ||
                                            !updated.artwork?.phoneCoversByLang.isNullOrEmpty() ||
                                            updated.songs.any { s -> s.versions.values.any { it.coverUrl.isNotBlank() } }
                                        val hasWide = !updated.artwork?.tvWideUrl.isNullOrBlank() ||
                                            !updated.artwork?.tvWideByLang.isNullOrEmpty() ||
                                            updated.songs.any { s -> s.tvWideUrl.isNotBlank() || s.versions.values.any { it.tvWideUrl.isNotBlank() } }
                                        val missing = buildList {
                                            if (movieName.isBlank()) add("Movie Name")
                                            if (musicDir.isBlank()) add("Music Director")
                                            if (!hasPhone) add("Phone Cover (2:3)")
                                            if (!hasWide) add("TV Wide Banner (16:9)")
                                        }
                                        if (missing.isNotEmpty()) {
                                            artworkWarn = "Required: ${missing.joinToString(", ")}"
                                            return@EditArtworkDialog
                                        }
                                        artworkWarn = null
                                        val sigInput = "localised-soundtrack:$slug:${langs.joinToString(",")}:${songGroups.size}"
                                        val sig = sha256Hex(sigInput).take(16)
                                        val payload = buildJsonObject {
                                            put("client", "localised-soundtrack-desktop")
                                            put("integrity", sig)
                                            put("movie", movieName.trim())
                                            put("movie_slug", slug)
                                            if (yr != null) put("year", yr)
                                            put("music_director", musicDir.trim())
                                            putJsonArray("languages") { langs.forEach { add(it) } }
                                            putJsonObject("artwork") {
                                                val art = updated.artwork
                                                if (!art?.phoneCoverUrl.isNullOrBlank()) put("phone_cover_url", art!!.phoneCoverUrl)
                                                if (!art?.tvWideUrl.isNullOrBlank()) put("tv_wide_url", art!!.tvWideUrl)
                                                put("tv_position", art?.tvPosition?.ifBlank { "center" } ?: "center")
                                                if (!art?.phoneCoversByLang.isNullOrEmpty()) {
                                                    putJsonObject("phone_covers_by_lang") {
                                                        art!!.phoneCoversByLang.forEach { (l, u) -> put(l, u) }
                                                    }
                                                }
                                                if (!art?.tvWideByLang.isNullOrEmpty()) {
                                                    putJsonObject("tv_wide_by_lang") {
                                                        art!!.tvWideByLang.forEach { (l, w) ->
                                                            putJsonObject(l) {
                                                                put("url", w.url)
                                                                put("position", w.position)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            putJsonObject("beat_verification") {
                                                put("verified", true)
                                                put("groups", songGroups.size)
                                            }
                                            putJsonArray("songs") {
                                                updated.songs.forEach { s ->
                                                    add(buildJsonObject {
                                                        put("slug", s.slug)
                                                        put("canonical_title", s.canonicalTitle)
                                                        if (s.approxDurationSec > 0) put("approx_duration_sec", s.approxDurationSec)
                                                        putJsonObject("versions") {
                                                            s.versions.forEach { (l, v) ->
                                                                putJsonObject(l) {
                                                                    put("title", v.title)
                                                                    if (v.id.isNotBlank()) put("id", v.id)
                                                                    if (v.ytId.isNotBlank()) put("yt_id", v.ytId)
                                                                    if (v.durationSec > 0) put("duration_sec", v.durationSec)
                                                                    if (v.singers.isNotBlank()) put("singers", v.singers)
                                                                    if (v.coverUrl.isNotBlank()) put("cover_url", v.coverUrl)
                                                                    if (v.tvWideUrl.isNotBlank()) put("tv_wide_url", v.tvWideUrl)
                                                                    if (v.tvPosition.isNotBlank()) put("tv_position", v.tvPosition)
                                                                }
                                                            }
                                                        }
                                                    })
                                                }
                                            }
                                        }
                                        val title = "New Movie: ${movieName.trim()}${if (yr != null) " ($yr)" else ""}"
                                        val body = "### New Movie Request (Beat Verified)\n\n```json\n${SoundtrackApi.json.encodeToString(payload)}\n```"
                                        onSubmitIssue(title, body)
                                    },
                                    embedded = true,
                                    submitLabel = "Submit Movie Request",
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            if (hasOpenedTmdb) {
                                TmdbWebViewPane(
                                    initialQuery = movieName,
                                    visible = showTmdbWebView,
                                    onBackToLocalised = { showTmdbWebView = false },
                                    modifier = if (showTmdbWebView) Modifier.fillMaxSize() else Modifier.size(0.dp),
                                )
                            }
                        }
                    }

                    else -> {}
                }
            }
        }
    }
}

@Composable
private fun PairSlotBox(
    label: String,
    entry: SelectedAlbumEntry?,
    availableOtherEntries: List<SelectedAlbumEntry>,
    onMoveToLang: (String) -> Unit,
    onPullEntry: (SelectedAlbumEntry) -> Unit,
    onGoToSearch: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entry == null) {
        var addMenuOpen by remember { mutableStateOf(false) }
        Box(modifier = modifier) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x33F59E0B))
                    .border(1.dp, Color(0x66F59E0B), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("$label\nMissing", color = Color(0xFFFBBF24), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color(0x33F59E0B))
                        .border(1.dp, Color(0x99F59E0B), CircleShape)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable { addMenuOpen = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("+", color = Color(0xFFFBBF24), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
            DropdownMenu(
                expanded = addMenuOpen,
                onDismissRequest = { addMenuOpen = false },
                modifier = Modifier.background(Color(0xFF141524)),
            ) {
                availableOtherEntries.forEach { cand ->
                    DropdownMenuItem(
                        text = { Text("Move from ${cand.language.uppercase()}: ${cand.album.songs.size} tracks", color = Color.White, fontSize = 12.sp) },
                        onClick = { addMenuOpen = false; onPullEntry(cand) },
                    )
                }
                DropdownMenuItem(
                    text = { Text("+ Search / Add in Step 1", color = AppColors.Accent2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    onClick = { addMenuOpen = false; onGoToSearch() },
                )
            }
        }
    } else {
        var moveMenuOpen by remember { mutableStateOf(false) }
        Box(modifier = modifier) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x550A0B16))
                    .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(10.dp))
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (entry.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = entry.imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(32.dp).clip(RoundedCornerShape(6.dp)),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(label, color = AppColors.Accent2, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    Text("${entry.album.songs.size} tracks", color = Color.White, fontSize = 11.sp, maxLines = 1)
                }
                Text(
                    "⇄",
                    color = AppColors.Accent2,
                    fontSize = 12.sp,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).clickable { moveMenuOpen = true },
                )
                Text(
                    "✕",
                    color = AppColors.DangerText,
                    fontSize = 11.sp,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onRemove),
                )
            }
            DropdownMenu(
                expanded = moveMenuOpen,
                onDismissRequest = { moveMenuOpen = false },
                modifier = Modifier.background(Color(0xFF141524)),
            ) {
                KNOWN_LANGS.take(7).forEach { targetLang ->
                    if (targetLang != entry.language.lowercase()) {
                        DropdownMenuItem(
                            text = { Text("Move $label to ${targetLang.uppercase()}", color = Color.White, fontSize = 12.sp) },
                            onClick = { moveMenuOpen = false; onMoveToLang(targetLang) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepPill(label: String, active: Boolean, done: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                when {
                    active -> AppColors.Accent2
                    done -> Color(0x3322C55E)
                    else -> Color.Transparent
                }
            )
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text = if (done) "✓ $label" else label,
            color = if (active) Color.White else if (done) Color(0xFF4ADE80) else AppColors.Muted,
            fontSize = 12.sp,
            fontWeight = if (active || done) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
