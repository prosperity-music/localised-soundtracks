package com.prosperity.soundtrack.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.prosperity.soundtrack.data.SoundtrackApi
import com.prosperity.soundtrack.model.*
import com.prosperity.soundtrack.sha256Hex
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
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
    if ((jioSongs.size == 1) != (ytmSongs.size == 1)) {
        score -= 500
    }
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
        val isSingle = entry.album.songs.size == 1
        val baseKey = when {
            isSingle -> "$baseLang (single)"
            isOst -> "$baseLang (OST)"
            else -> baseLang
        }
        var key = baseKey
        var idx = 2
        while (entry.source in (usedBuckets[key] ?: emptySet())) {
            key = if (isSingle) "$baseLang (single #$idx)" else if (isOst) "$baseLang (OST #$idx)" else "$baseLang #$idx"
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
        val ySingle = ytm.album.songs.size == 1
        jioAlbums.filter { it.language.lowercase() == lang && it.id !in usedJioIds && (it.album.songs.size == 1) == ySingle }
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

private fun cleanSongTitle(raw: String): String =
    raw
        .replace(Regex("""\s*[\(\[](?:From\s*["“'][^"”'\)\]]+["”']|From\s+[^\)\]]+)[\)\]]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*\((?:Original\s+(?:Motion\s+Picture\s+)?Soundtrack|Soundtrack|Hindi|Tamil|Telugu|Kannada|Malayalam|Marathi|Bengali|Punjabi|Motion\s+Picture)[^)]*\)""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*-\s*(?:Hindi|Tamil|Telugu|Kannada|Malayalam|Marathi|Bengali|Punjabi|Single)$""", RegexOption.IGNORE_CASE), "")
        .trim()

private fun songCleanMatchScore(aTitle: String, aDur: Int, aSingers: String, bTitle: String, bDur: Int, bSingers: String): Int {
    val ac = cleanSongTitle(aTitle).lowercase().replace(Regex("[^a-z0-9]"), "")
    val bc = cleanSongTitle(bTitle).lowercase().replace(Regex("[^a-z0-9]"), "")
    if (ac.isEmpty() || bc.isEmpty()) return -100
    val titleOk = ac == bc || ac.contains(bc.take(6)) || bc.contains(ac.take(6))
    val durDiff = if (aDur > 0 && bDur > 0) abs(aDur - bDur) else 99
    if (!titleOk && durDiff > 4) return -100
    var score = if (ac == bc) 60 else if (titleOk) 35 else 0
    if (durDiff <= 2) score += 40 else if (durDiff <= 4) score += 25 else if (aDur > 0 && bDur > 0) score -= durDiff * 5
    val aArtists = aSingers.lowercase().split(",", "&").map { it.trim() }.filter { it.length >= 3 }
    val bLow = bSingers.lowercase()
    if (aArtists.any { bLow.contains(it) }) score += 25
    return score
}

private fun mergeSingleAlbumsIntoGroups(
    baseGroups: List<WizardSongGroup>,
    singleAlbums: List<SelectedAlbumEntry>,
): List<WizardSongGroup> {
    if (singleAlbums.isEmpty()) return baseGroups
    val groups = baseGroups.toMutableList()
    var gid = (groups.maxOfOrNull { it.id } ?: 0L) + 1L
    for (single in singleAlbums) {
        val rawSong = single.album.songs.firstOrNull() ?: continue
        val lang = single.language.lowercase().ifBlank { "hindi" }
        val cleaned = cleanSongTitle(rawSong.title).ifBlank { rawSong.title }
        val fs = rawSong.copy(
            title = cleaned,
            album = rawSong.album.ifBlank { single.title },
            albumId = if (single.source == "saavn") single.id else rawSong.albumId,
            ytAlbumId = if (single.source == "ytm") single.id else rawSong.ytAlbumId,
        )
        val bestIdx = groups.indices.maxByOrNull { gi ->
            val g = groups[gi]
            val ref = g.versions[lang]?.toFetchedSong() ?: g.versions.values.firstOrNull()?.toFetchedSong()
            songCleanMatchScore(
                cleaned, fs.durationSec, fs.singers,
                ref?.title ?: g.canonicalTitle, ref?.durationSec ?: g.approxDurationSec, ref?.singers ?: "",
            )
        }
        val bestScore = bestIdx?.let { gi ->
            val g = groups[gi]
            val ref = g.versions[lang]?.toFetchedSong() ?: g.versions.values.firstOrNull()?.toFetchedSong()
            songCleanMatchScore(
                cleaned, fs.durationSec, fs.singers,
                ref?.title ?: g.canonicalTitle, ref?.durationSec ?: g.approxDurationSec, ref?.singers ?: "",
            )
        } ?: -100

        if (bestIdx != null && bestScore >= 40) {
            val g = groups[bestIdx]
            val curSlot = g.versions[lang] ?: WizardSongSlot()
            val updatedSlot = if (single.source == "saavn") {
                when {
                    curSlot.jio == null -> curSlot.copy(jio = fs)
                    curSlot.jio.jioSaavnId != fs.jioSaavnId && curSlot.altJio.none { it.jioSaavnId == fs.jioSaavnId } ->
                        curSlot.copy(altJio = curSlot.altJio + fs)
                    else -> curSlot
                }
            } else {
                when {
                    curSlot.ytm == null -> curSlot.copy(ytm = fs)
                    curSlot.ytm.ytId != fs.ytId && curSlot.altYtm.none { it.ytId == fs.ytId } ->
                        curSlot.copy(altYtm = curSlot.altYtm + fs)
                    else -> curSlot
                }
            }
            val newVers = LinkedHashMap(g.versions)
            newVers[lang] = updatedSlot
            groups[bestIdx] = g.copy(versions = newVers)
        } else {
            val slot = if (single.source == "saavn") WizardSongSlot(jio = fs) else WizardSongSlot(ytm = fs)
            groups.add(
                WizardSongGroup(
                    id = gid++,
                    canonicalTitle = cleaned,
                    approxDurationSec = fs.durationSec,
                    versions = linkedMapOf(lang to slot),
                )
            )
        }
    }
    return groups
}

fun buildAutoSongGroups(selectedAlbums: List<SelectedAlbumEntry>): List<WizardSongGroup> {
    if (selectedAlbums.isEmpty()) return emptyList()
    val pairKeys = computeAlbumPairKeys(selectedAlbums)
    val multiAlbums = selectedAlbums.filter { it.album.songs.size != 1 }
    val singleAlbums = selectedAlbums.filter { it.album.songs.size == 1 }
    val baseInput = if (multiAlbums.isNotEmpty()) multiAlbums else selectedAlbums

    val byLang = baseInput.groupBy { pairKeys[it.id] ?: it.language.lowercase().ifBlank { "hindi" } }
    val slotsPerLang = LinkedHashMap<String, MutableList<WizardSongSlot>>()
    for ((lang, entries) in byLang) {
        val jioEntry = entries.firstOrNull { it.source == "saavn" }
        val ytmEntry = entries.firstOrNull { it.source == "ytm" }
        val jio = jioEntry?.album?.songs.orEmpty().map {
            it.copy(
                title = cleanSongTitle(it.title).ifBlank { it.title },
                album = it.album.ifBlank { jioEntry?.title ?: "" },
                albumId = it.albumId.ifBlank { jioEntry?.id ?: "" },
            )
        }
        val ytm = ytmEntry?.album?.songs.orEmpty().map {
            it.copy(
                title = cleanSongTitle(it.title).ifBlank { it.title },
                album = it.album.ifBlank { ytmEntry?.title ?: "" },
                ytAlbumId = it.ytAlbumId.ifBlank { ytmEntry?.id ?: "" },
            )
        }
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
            ytm.indices.filter { it !in usedYtm }.forEach { yi ->
                combined.add(WizardSongSlot(jio = null, ytm = ytm[yi]))
            }
            slotsPerLang[lang] = combined
        } else if (jio.isNotEmpty()) {
            slotsPerLang[lang] = jio.map { WizardSongSlot(jio = it) }.toMutableList()
        } else {
            slotsPerLang[lang] = ytm.map { WizardSongSlot(ytm = it) }.toMutableList()
        }
    }

    val maxCount = slotsPerLang.values.maxOfOrNull { it.size } ?: 0
    val baseLang = slotsPerLang.maxByOrNull { it.value.size }?.key
    var gid = 1L
    val groups = if (baseLang != null) {
        (0 until maxCount).map { idx ->
            val vers = LinkedHashMap<String, WizardSongSlot>()
            for ((lang, list) in slotsPerLang) {
                list.getOrNull(idx)?.let { vers[lang] = it }
            }
            val baseSlot = vers[baseLang] ?: vers.values.firstOrNull()
            WizardSongGroup(
                id = gid++,
                canonicalTitle = cleanSongTitle(baseSlot?.displayTitle.orEmpty()).ifBlank { "Track ${idx + 1}" },
                approxDurationSec = baseSlot?.displayDurationSec ?: 0,
                versions = vers,
            )
        }.toMutableList()
    } else {
        mutableListOf()
    }

    // Merge 1-song single albums cleanly into matching existing groups (or create a clean-titled group)
    return if (multiAlbums.isNotEmpty() && singleAlbums.isNotEmpty()) {
        mergeSingleAlbumsIntoGroups(groups, singleAlbums)
    } else {
        groups
    }
}

private val TMDB_LANG_MAP = mapOf(
    "ta" to "tamil", "te" to "telugu", "hi" to "hindi",
    "kn" to "kannada", "ml" to "malayalam", "mr" to "marathi",
    "bn" to "bengali", "pa" to "punjabi", "en" to "english",
)

private fun findExistingMovieMatch(tm: TmdbMovieItem, existingMovies: List<MovieEntry>): MovieEntry? {
    existingMovies.firstOrNull { it.tmdbId != null && it.tmdbId == tm.tmdbId }?.let { return it }
    val tmSlug = tm.title.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
    val mappedLang = TMDB_LANG_MAP[tm.lang.lowercase()]
    return existingMovies.firstOrNull { ex ->
        if (ex.tmdbId != null) return@firstOrNull false
        val nameOk = ex.movieSlug == tmSlug || ex.movie.equals(tm.title.trim(), ignoreCase = true)
        val yearOk = tm.year == null || ex.year == 0 || ex.year == tm.year
        val langOk = mappedLang == null || ex.languages.isEmpty() || mappedLang in ex.languages
        nameOk && yearOk && langOk
    }
}

@Composable
fun AddStep1SearchView(
    query: String,
    yearFilter: String,
    selectedAlbums: List<SelectedAlbumEntry>,
    existingMovies: List<MovieEntry> = emptyList(),
    confirmedTmdb: TmdbMovieItem? = null,
    onConfirmTmdb: (TmdbMovieItem?) -> Unit = {},
    onSelectExistingDbMovie: (MovieEntry) -> Unit = {},
    onQueryChange: (String) -> Unit = {},
    onToggleAlbum: (SearchAlbumResult) -> Unit,
    onToggleDirectAlbum: (SelectedAlbumEntry) -> Unit = {},
    onRemoveSelected: (String) -> Unit,
    onNext: () -> Unit,
    onCancel: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var tmdbQuery by remember { mutableStateOf("") }
    var tmdbResults by remember { mutableStateOf<List<TmdbMovieItem>>(emptyList()) }
    var tmdbLoading by remember { mutableStateOf(false) }
    var tmdbErr by remember { mutableStateOf<String?>(null) }
    var pendingConfirm by remember { mutableStateOf<TmdbMovieItem?>(null) }
    var pendingDbMovie by remember { mutableStateOf<MovieEntry?>(null) }

    var saavnResults by remember { mutableStateOf<List<SearchAlbumResult>>(emptyList()) }
    var ytmResults by remember { mutableStateOf<List<SearchAlbumResult>>(emptyList()) }
    var saavnTotal by remember { mutableStateOf(0) }
    var saavnNextToken by remember { mutableStateOf<String?>(null) }
    var ytmNextToken by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var localYearFilter by remember(yearFilter) { mutableStateOf(yearFilter) }
    var selectedLangFilter by remember { mutableStateOf("all") }
    var langMenuOpen by remember { mutableStateOf(false) }
    var searchModeSongs by remember { mutableStateOf(false) }
    var songHitsMap by remember { mutableStateOf<Map<String, FetchedSong>>(emptyMap()) }
    val indianLangs = remember {
        listOf("all", "hindi", "tamil", "telugu", "kannada", "malayalam", "marathi", "bengali", "punjabi", "gujarati", "bhojpuri")
    }

    LaunchedEffect(tmdbQuery) {
        val q = tmdbQuery.trim()
        if (q.length < 2) {
            tmdbResults = emptyList()
            tmdbErr = null
            tmdbLoading = false
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(80)
        tmdbLoading = true
        tmdbErr = null
        try {
            tmdbResults = SoundtrackApi.searchTmdbMovies(q)
        } catch (e: Exception) {
            tmdbResults = emptyList()
            tmdbErr = e.message ?: "TMDB search failed"
        } finally {
            tmdbLoading = false
        }
    }

    LaunchedEffect(query, confirmedTmdb?.tmdbId, selectedLangFilter, searchModeSongs) {
        if (confirmedTmdb == null) return@LaunchedEffect
        val q = query.trim()
        if (q.length < 2) {
            saavnResults = emptyList()
            ytmResults = emptyList()
            songHitsMap = emptyMap()
            saavnTotal = 0
            saavnNextToken = null
            ytmNextToken = null
            return@LaunchedEffect
        }
        val saavnQ = if (selectedLangFilter == "all" || q.contains(selectedLangFilter, ignoreCase = true)) q else "$q $selectedLangFilter"
        kotlinx.coroutines.delay(80)
        saavnResults = emptyList()
        ytmResults = emptyList()
        songHitsMap = emptyMap()
        loading = true
        errMsg = null
        saavnTotal = 0
        saavnNextToken = null
        ytmNextToken = null
        try {
            coroutineScope {
                val errs = mutableListOf<String>()
                if (searchModeSongs) {
                    val jioJob = launch {
                        val r = runCatching { SoundtrackApi.searchJioSaavnSongs(saavnQ) }
                        r.getOrNull()?.let { songs ->
                            val newMap = songHitsMap.toMutableMap()
                            saavnResults = songs.take(10).mapNotNull { fs ->
                                val sid = fs.jioSaavnId.ifBlank { return@mapNotNull null }
                                val key = "song:saavn:$sid"
                                newMap[key] = fs
                                SearchAlbumResult(
                                    source = "saavn",
                                    id = key,
                                    title = fs.title,
                                    language = fs.language,
                                    subtitle = listOfNotNull(
                                        fmtDur(fs.durationSec).takeIf { fs.durationSec > 0 },
                                        fs.language.ifBlank { null },
                                        fs.singers.ifBlank { null },
                                    ).joinToString(" · "),
                                    image = fs.coverUrl,
                                    songCount = 1,
                                )
                            }
                            songHitsMap = newMap
                            loading = false
                        } ?: r.exceptionOrNull()?.let { errs += "JioSaavn: ${it.message ?: "error"}" }
                    }
                    val ytmJob = launch {
                        val r = runCatching { SoundtrackApi.searchYtmSongs(q) }
                        r.getOrNull()?.let { songs ->
                            val newMap = songHitsMap.toMutableMap()
                            ytmResults = songs.take(10).mapNotNull { fs ->
                                val yid = fs.ytId.ifBlank { return@mapNotNull null }
                                val key = "song:ytm:$yid"
                                newMap[key] = fs
                                SearchAlbumResult(
                                    source = "ytm",
                                    id = key,
                                    title = fs.title,
                                    subtitle = listOfNotNull(
                                        fmtDur(fs.durationSec).takeIf { fs.durationSec > 0 },
                                        "YTM Song",
                                        fs.singers.ifBlank { null },
                                    ).joinToString(" · "),
                                    image = fs.coverUrl,
                                    songCount = 1,
                                )
                            }
                            songHitsMap = newMap
                            loading = false
                        } ?: r.exceptionOrNull()?.let { errs += "YT Music: ${it.message ?: "error"}" }
                    }
                    jioJob.join()
                    ytmJob.join()
                } else {
                    val jioJob = launch {
                        val r = runCatching { SoundtrackApi.searchJioSaavnAlbumsPaged(saavnQ, 1) }
                        r.getOrNull()?.let { jp ->
                            saavnResults = jp.items.take(50)
                            saavnTotal = saavnResults.size
                            loading = false
                        } ?: r.exceptionOrNull()?.let { errs += "JioSaavn: ${it.message ?: "error"}" }
                    }
                    val ytmJob = launch {
                        val r = runCatching { SoundtrackApi.searchYtmAlbumsPaged(q, null) }
                        r.getOrNull()?.let { yp ->
                            ytmResults = yp.items.take(50)
                            loading = false
                        } ?: r.exceptionOrNull()?.let { errs += "YT Music: ${it.message ?: "error"}" }
                    }
                    jioJob.join()
                    ytmJob.join()
                }
                if (errs.isNotEmpty()) {
                    errMsg = errs.joinToString(" | ")
                }
            }
        } finally {
            loading = false
        }
    }

    fun loadMoreAlbums() {
        val q = query.trim()
        if (q.length < 2 || loading || loadingMore) return
        val sNext = saavnNextToken?.toIntOrNull()
        val yNext = ytmNextToken
        if (sNext == null && yNext == null) return
        val saavnQ = if (selectedLangFilter == "all" || q.contains(selectedLangFilter, ignoreCase = true)) q else "$q $selectedLangFilter"
        scope.launch {
            loadingMore = true
            try {
                val (jioRes, ytmRes) = coroutineScope {
                    val jioD = if (sNext != null) async { runCatching { SoundtrackApi.searchJioSaavnAlbumsPaged(saavnQ, sNext) } } else null
                    val ytmD = if (yNext != null) async { runCatching { SoundtrackApi.searchYtmAlbumsPaged(q, yNext) } } else null
                    jioD?.await() to ytmD?.await()
                }
                jioRes?.getOrNull()?.let { jp ->
                    val existing = saavnResults.mapTo(HashSet()) { it.id }
                    saavnResults = saavnResults + jp.items.filter { it.id !in existing }
                    if (jp.total > 0) saavnTotal = jp.total
                    saavnNextToken = jp.nextToken
                } ?: run { if (jioRes?.isFailure == true) saavnNextToken = null }
                ytmRes?.getOrNull()?.let { yp ->
                    val existing = ytmResults.mapTo(HashSet()) { it.id }
                    ytmResults = ytmResults + yp.items.filter { it.id !in existing }
                    ytmNextToken = yp.nextToken
                } ?: run { if (ytmRes?.isFailure == true) ytmNextToken = null }
            } finally {
                loadingMore = false
            }
        }
    }

    val yrInt = localYearFilter.trim().takeIf { it.length == 4 }?.toIntOrNull()
    val selectedSingleTrackKeys = remember(selectedAlbums) {
        buildSet {
            selectedAlbums.filter { it.album.songs.size == 1 }.forEach { sel ->
                sel.album.songs.forEach { s ->
                    if (s.jioSaavnId.isNotBlank()) add("saavn:${s.jioSaavnId}")
                    if (s.ytId.isNotBlank()) add("ytm:${s.ytId}")
                }
            }
        }
    }
    val selectedSingleAlbumKeys = remember(selectedAlbums) {
        buildSet {
            selectedAlbums.filter { it.album.songs.size == 1 }.forEach { sel ->
                add("${sel.source}:${sel.id}")
                sel.album.songs.forEach { s ->
                    if (s.albumId.isNotBlank()) add("saavn:${s.albumId}")
                    if (s.ytAlbumId.isNotBlank()) add("ytm:${s.ytAlbumId}")
                }
            }
        }
    }
    val selectedTrackIds = remember(selectedAlbums) {
        buildSet {
            selectedAlbums.filter { it.album.songs.size > 1 }.forEach { sel ->
                sel.album.songs.forEach { s ->
                    if (s.jioSaavnId.isNotBlank()) add("saavn:${s.jioSaavnId}")
                    if (s.ytId.isNotBlank()) add("ytm:${s.ytId}")
                }
            }
        }
    }
    val selectedMultiAlbumIds = remember(selectedAlbums) {
        selectedAlbums.filter { it.album.songs.size > 1 }.mapTo(HashSet()) { "${it.source}:${it.id}" }
    }
    val combinedResults = remember(saavnResults, ytmResults, yrInt, selectedLangFilter, searchModeSongs, selectedTrackIds, selectedMultiAlbumIds) {
        val jFiltered = saavnResults.filter { item ->
            val yearOk = searchModeSongs || yrInt == null || (item.year != null && item.year == yrInt)
            val langOk = selectedLangFilter == "all" || item.language.equals(selectedLangFilter, ignoreCase = true)
            val notInAlbum = if (!searchModeSongs) true else {
                val fs = songHitsMap[item.id]
                val rawId = item.id.removePrefix("song:saavn:")
                "saavn:$rawId" !in selectedTrackIds && (fs == null || fs.albumId.isBlank() || "saavn:${fs.albumId}" !in selectedMultiAlbumIds)
            }
            yearOk && langOk && notInAlbum
        }
        val yFiltered = ytmResults.filter { item ->
            val yearOk = searchModeSongs || yrInt == null || (item.year != null && item.year == yrInt)
            val notInAlbum = if (!searchModeSongs) true else {
                val fs = songHitsMap[item.id]
                val rawId = item.id.removePrefix("song:ytm:")
                "ytm:$rawId" !in selectedTrackIds && (fs == null || fs.ytAlbumId.isBlank() || "ytm:${fs.ytAlbumId}" !in selectedMultiAlbumIds)
            }
            yearOk && notInAlbum
        }
        val interleaved = mutableListOf<SearchAlbumResult>()
        val maxLen = maxOf(jFiltered.size, yFiltered.size)
        for (i in 0 until maxLen) {
            if (i < jFiltered.size) interleaved += jFiltered[i]
            if (i < yFiltered.size) interleaved += yFiltered[i]
        }
        interleaved.distinctBy { "${it.source}:${it.id}" }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (confirmedTmdb == null) {
            // 6-column Movie Grid (A-Z DB movies when search is empty, TMDB results when searching)
            val dbGridState = rememberLazyGridState()
            val tmdbGridState = rememberLazyGridState()
            val sortedDbMovies = remember(existingMovies) {
                existingMovies.sortedWith(
                    compareBy<MovieEntry>(
                        {
                            val ch = it.movie.trim().firstOrNull()?.uppercaseChar()
                            if (ch != null && ch in 'A'..'Z') 0 else 1
                        },
                        { it.movie.trim().lowercase() },
                    )
                )
            }
            val letterStartIndex = remember(sortedDbMovies) {
                buildMap<Char, Int> {
                    sortedDbMovies.forEachIndexed { idx, m ->
                        val ch = m.movie.trim().firstOrNull()?.uppercaseChar()
                        val key = if (ch != null && ch in 'A'..'Z') ch else '#'
                        if (key !in this) put(key, idx)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 96.dp, end = 96.dp, bottom = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (tmdbLoading) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = AppColors.Accent2, modifier = Modifier.size(34.dp))
                        Text("Searching TMDB...", color = AppColors.Muted, fontSize = 12.5.sp)
                    }
                } else if (tmdbErr != null) {
                    Text("TMDB Error: $tmdbErr", color = AppColors.DangerText, fontSize = 13.sp)
                } else if (tmdbQuery.trim().length >= 2 && tmdbResults.isEmpty()) {
                    Text("No TMDB movies found for \"${tmdbQuery.trim()}\"", color = AppColors.Muted, fontSize = 13.5.sp)
                } else if (tmdbQuery.trim().length < 2 && sortedDbMovies.isNotEmpty()) {
                    LazyVerticalGrid(
                        state = dbGridState,
                        columns = GridCells.Fixed(6),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 104.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        gridItems(sortedDbMovies, key = { it.movieSlug }) { m ->
                            MovieCard(
                                movie = m,
                                activeLang = "all",
                                modifier = Modifier.animateItem(),
                                onClick = { _, _, _ ->
                                    pendingConfirm = null
                                    pendingDbMovie = m
                                },
                            )
                        }
                    }
                } else if (tmdbResults.isNotEmpty()) {
                    LazyVerticalGrid(
                        state = tmdbGridState,
                        columns = GridCells.Fixed(6),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 104.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        gridItems(tmdbResults, key = { it.tmdbId }) { tm ->
                            val interaction = remember { MutableInteractionSource() }
                            val hovered by interaction.collectIsHoveredAsState()
                            val scale by animateFloatAsState(
                                targetValue = if (hovered) 1.035f else 1f,
                                animationSpec = tween(180, easing = FastOutSlowInEasing),
                            )
                            val matchedDb = remember(tm.tmdbId, existingMovies) {
                                findExistingMovieMatch(tm, existingMovies)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { scaleX = scale; scaleY = scale }
                                    .hoverable(interaction)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable {
                                        if (matchedDb != null) {
                                            pendingConfirm = null
                                            pendingDbMovie = matchedDb
                                        } else {
                                            pendingDbMovie = null
                                            pendingConfirm = tm
                                        }
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(2f / 3f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(AppColors.Card)
                                        .border(
                                            1.dp,
                                            if (hovered) Color(0x88FFFFFF) else AppColors.BorderSoft,
                                            RoundedCornerShape(14.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (tm.posterUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = tm.posterUrl,
                                            contentDescription = tm.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(Icons.Rounded.Movie, null, tint = AppColors.Muted, modifier = Modifier.size(36.dp))
                                    }
                                    if (matchedDb != null) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(top = 8.dp, start = 8.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Color(0xDD10B981))
                                                .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(999.dp))
                                                .padding(horizontal = 8.dp, vertical = 3.dp),
                                        ) {
                                            Text(
                                                "Already Added",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = tm.title,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (tm.year != null) {
                                    Text("${tm.year}", color = AppColors.Muted, fontSize = 11.5.sp)
                                }
                            }
                        }
                    }
                }
            }

            // Bottom TMDB Search Bar (slightly above bottom) with auto-focus
            val tmdbFocusRequester = remember { FocusRequester() }
            if (!tmdbLoading && tmdbErr == null && tmdbQuery.trim().length < 2 && sortedDbMovies.isNotEmpty()) {
                AlphabetIndexRail(
                    availableLetters = letterStartIndex.keys,
                    onLetterSelected = { ch ->
                        val idx = letterStartIndex[ch] ?: return@AlphabetIndexRail
                        scope.launch { dbGridState.animateScrollToItem(idx) }
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .padding(end = 12.dp),
                )
            }

            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(80)
                runCatching { tmdbFocusRequester.requestFocus() }
            }
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 36.dp)
                    .width(460.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xE6141524))
                    .border(1.dp, AppColors.Border, RoundedCornerShape(999.dp))
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = AppColors.Accent2, modifier = Modifier.size(20.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (tmdbQuery.isEmpty()) {
                        Text("Search movie on TMDB (e.g. King)...", color = AppColors.Muted, fontSize = 14.sp)
                    }
                    androidx.compose.foundation.text.BasicTextField(
                        value = tmdbQuery,
                        onValueChange = { tmdbQuery = it },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(AppColors.Accent2),
                        modifier = Modifier.fillMaxWidth().focusRequester(tmdbFocusRequester),
                    )
                }
                if (tmdbQuery.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Clear",
                        tint = AppColors.Muted,
                        modifier = Modifier.size(18.dp).pointerHoverIcon(PointerIcon.Hand).clickable { tmdbQuery = "" },
                    )
                }
            }

            // Top-Right 6s Confirmation Popup (for DB Edit or New TMDB Add)
            val confirmKey: String? = pendingDbMovie?.movieSlug ?: pendingConfirm?.tmdbId?.toString()
            if (confirmKey != null) {
                val dbM = pendingDbMovie
                val tm = pendingConfirm
                val timerProgress = remember(confirmKey) { androidx.compose.animation.core.Animatable(1f) }
                LaunchedEffect(confirmKey) {
                    timerProgress.snapTo(1f)
                    timerProgress.animateTo(0f, tween(durationMillis = 6000, easing = LinearEasing))
                    pendingConfirm = null
                    pendingDbMovie = null
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 12.dp, end = 24.dp)
                        .width(340.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xF5141524))
                        .border(1.dp, AppColors.Border, RoundedCornerShape(16.dp)),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val msg = if (dbM != null) {
                            "Are you sure to update?"
                        } else {
                            "Are you sure you want to add \"${tm!!.title}${if (tm.year != null) " (${tm.year})" else ""}\" in DB?"
                        }
                        Text(
                            msg,
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassButton(text = "Cancel", onClick = { pendingConfirm = null; pendingDbMovie = null })
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    pendingConfirm = null
                                    pendingDbMovie = null
                                    if (dbM != null) {
                                        onSelectExistingDbMovie(dbM)
                                    } else if (tm != null) {
                                        onQueryChange(tm.title)
                                        onConfirmTmdb(tm)
                                    }
                                },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Accent2),
                            ) {
                                Text(if (dbM != null) "Yes, Edit" else "Yes, Add", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    LinearProgressIndicator(
                        progress = { timerProgress.value },
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                        color = AppColors.Accent2,
                        trackColor = Color(0x22FFFFFF),
                    )
                }
            }
        } else {
            val albumGridState = rememberLazyGridState()
            val selectedIds = remember(selectedAlbums) { selectedAlbums.map { it.id }.toSet() }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 96.dp, end = 96.dp, top = 6.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        GlassButton(text = "Change Movie", icon = Icons.Rounded.ChevronLeft, onClick = { onConfirmTmdb(null) })
                        Text(
                            "TMDB: ${confirmedTmdb.title}${if (confirmedTmdb.year != null) " (${confirmedTmdb.year})" else ""}",
                            color = Color(0xFFD6E0FF),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (!loading && combinedResults.isNotEmpty()) {
                            val totalLabel = if (saavnTotal > saavnResults.size) "${combinedResults.size} / $saavnTotal+" else "${combinedResults.size}"
                            Text(
                                text = totalLabel,
                                color = AppColors.Muted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(AppColors.Card)
                                .border(1.dp, AppColors.Border, RoundedCornerShape(999.dp))
                                .padding(3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            listOf(false to "Albums", true to "Songs").forEach { (isSongMode, label) ->
                                val active = searchModeSongs == isSongMode
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (active) AppColors.Accent2 else Color.Transparent)
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable { searchModeSongs = isSongMode }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        color = if (active) Color.White else AppColors.Muted,
                                        fontSize = 12.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .width(240.dp)
                                .height(38.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(AppColors.Card)
                                .border(1.dp, AppColors.Border, RoundedCornerShape(999.dp))
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Search, null, tint = AppColors.Muted, modifier = Modifier.size(16.dp))
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) Text("Refine JioSaavn / YTM query...", color = AppColors.Muted, fontSize = 12.5.sp)
                                androidx.compose.foundation.text.BasicTextField(
                                    value = query,
                                    onValueChange = onQueryChange,
                                    singleLine = true,
                                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 12.5.sp),
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(AppColors.Accent2),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (query.isNotEmpty()) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Clear",
                                    tint = AppColors.Muted,
                                    modifier = Modifier.size(15.dp).pointerHoverIcon(PointerIcon.Hand).clickable { onQueryChange("") },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .width(92.dp)
                                .height(38.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(AppColors.Card)
                                .border(1.dp, if (yrInt != null) AppColors.Accent2 else AppColors.Border, RoundedCornerShape(999.dp))
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (localYearFilter.isEmpty()) Text("Year", color = AppColors.Muted, fontSize = 12.5.sp)
                                androidx.compose.foundation.text.BasicTextField(
                                    value = localYearFilter,
                                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) localYearFilter = it },
                                    singleLine = true,
                                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 12.5.sp),
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(AppColors.Accent2),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        Box {
                            Row(
                                modifier = Modifier
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(AppColors.Card)
                                    .border(1.dp, if (selectedLangFilter != "all") AppColors.Accent2 else AppColors.Border, RoundedCornerShape(999.dp))
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { langMenuOpen = true }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = if (selectedLangFilter == "all") "All Langs" else selectedLangFilter.replaceFirstChar { it.uppercase() },
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Icon(Icons.Rounded.ArrowDropDown, null, tint = AppColors.Muted, modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(
                                expanded = langMenuOpen,
                                onDismissRequest = { langMenuOpen = false },
                                containerColor = AppColors.SurfaceDark,
                            ) {
                                indianLangs.forEach { lang ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (lang == "all") "All Languages" else lang.replaceFirstChar { it.uppercase() },
                                                color = if (selectedLangFilter == lang) AppColors.Accent2 else Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = if (selectedLangFilter == lang) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        },
                                        onClick = {
                                            selectedLangFilter = lang
                                            langMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                if (loading) {
                    ShimmerAlbumGrid(modifier = Modifier.fillMaxWidth().weight(1f))
                } else {
                    if (errMsg != null) {
                        Text(errMsg!!, color = AppColors.DangerText, fontSize = 12.5.sp)
                    }
                    if (combinedResults.isNotEmpty()) {
                        LazyVerticalGrid(
                            state = albumGridState,
                            columns = GridCells.Fixed(7),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(bottom = 100.dp),
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        ) {
                            gridItems(combinedResults, key = { "${it.source}:${it.id}" }) { item ->
                                val isSongItem = item.id.startsWith("song:")
                                val songTrackKey = if (isSongItem) item.id.removePrefix("song:") else ""
                                val fsSong = if (isSongItem) songHitsMap[item.id] else null
                                val songAlbumKey = when {
                                    fsSong == null -> ""
                                    item.source == "saavn" && fsSong.albumId.isNotBlank() -> "saavn:${fsSong.albumId}"
                                    item.source == "ytm" && fsSong.ytAlbumId.isNotBlank() -> "ytm:${fsSong.ytAlbumId}"
                                    else -> ""
                                }
                                val isItemSelected = item.id in selectedIds ||
                                    (isSongItem && (songTrackKey in selectedSingleTrackKeys || (songAlbumKey.isNotBlank() && songAlbumKey in selectedSingleAlbumKeys))) ||
                                    (!isSongItem && "${item.source}:${item.id}" in selectedSingleAlbumKeys)
                                AlbumSquareCard(
                                    item = item,
                                    selected = isItemSelected,
                                    onClick = {
                                        if (isSongItem) {
                                            val fs = songHitsMap[item.id]
                                            if (fs != null) {
                                                val matchingExisting = selectedAlbums.firstOrNull { sel ->
                                                    sel.id == item.id ||
                                                        (sel.album.songs.size == 1 && sel.album.songs.any { s ->
                                                            (fs.jioSaavnId.isNotBlank() && s.jioSaavnId == fs.jioSaavnId) ||
                                                                (fs.ytId.isNotBlank() && s.ytId == fs.ytId)
                                                        })
                                                }
                                                if (matchingExisting != null) {
                                                    onRemoveSelected(matchingExisting.id)
                                                } else {
                                                    val fallbackLang = if (selectedLangFilter != "all") selectedLangFilter else fs.language
                                                    val lang = detectLanguageFromTitle(fs.title, fallbackLang)
                                                    onToggleDirectAlbum(
                                                        SelectedAlbumEntry(
                                                            id = item.id,
                                                            source = item.source,
                                                            title = fs.title,
                                                            language = lang,
                                                            year = confirmedTmdb.year,
                                                            imageUrl = fs.coverUrl,
                                                            album = FetchedAlbum(
                                                                title = fs.album.ifBlank { fs.title },
                                                                language = lang,
                                                                year = confirmedTmdb.year,
                                                                imageUrl = fs.coverUrl,
                                                                songs = listOf(fs),
                                                            ),
                                                        )
                                                    )
                                                }
                                            }
                                        } else {
                                            val matchingSongSel = selectedAlbums.firstOrNull { sel ->
                                                sel.id.startsWith("song:") && sel.album.songs.any { s ->
                                                    (item.source == "saavn" && s.albumId == item.id) ||
                                                        (item.source == "ytm" && s.ytAlbumId == item.id)
                                                }
                                            }
                                            if (matchingSongSel != null) {
                                                onRemoveSelected(matchingSongSel.id)
                                            } else {
                                                onToggleAlbum(item)
                                            }
                                        }
                                    },
                                )
                            }
                            if (loadingMore) {
                                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(7) }) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(color = AppColors.Accent2, modifier = Modifier.size(26.dp))
                                    }
                                }
                            }
                        }
                    }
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
private fun AlbumSquareCard(
    item: SearchAlbumResult,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        targetValue = if (hovered) 1.035f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    )
    val liftY by animateFloatAsState(
        targetValue = if (hovered) -4f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = liftY
            }
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) AppColors.Accent.copy(alpha = 0.22f)
                else if (hovered) AppColors.Card2
                else AppColors.Card
            )
            .border(
                width = if (selected || hovered) 1.5.dp else 1.dp,
                color = if (selected) AppColors.Accent else if (hovered) Color(0x55FFFFFF) else AppColors.BorderSoft,
                shape = RoundedCornerShape(16.dp),
            )
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp))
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

data class ReapplyDraft(
    val movieName: String,
    val yearStr: String,
    val musicDir: String,
    val phoneUrl: String,
    val wideUrl: String,
    val tvPosition: String,
    val songGroups: List<WizardSongGroup>,
)

fun parseReapplyIssue(issueBody: String): ReapplyDraft? {
    val m = Regex("```json\\s*(\\{.*?\\})\\s*```", RegexOption.DOT_MATCHES_ALL).find(issueBody) ?: return null
    val obj = runCatching { SoundtrackApi.json.parseToJsonElement(m.groupValues[1]).jsonObject }.getOrNull() ?: return null
    val movie = obj["movie"]?.jsonPrimitive?.contentOrNull ?: return null
    val year = obj["year"]?.jsonPrimitive?.intOrNull?.toString() ?: ""
    val dir = obj["music_director"]?.jsonPrimitive?.contentOrNull ?: ""
    val art = obj["artwork"]?.jsonObject
    val phoneUrl = art?.get("phone_cover_url")?.jsonPrimitive?.contentOrNull ?: ""
    val wideUrl = art?.get("tv_wide_url")?.jsonPrimitive?.contentOrNull ?: ""
    val tvPos = art?.get("tv_position")?.jsonPrimitive?.contentOrNull ?: "center"
    val songsArr = obj["songs"]?.jsonArray ?: return null
    val groups = songsArr.mapIndexed { idx, el ->
        val sObj = el.jsonObject
        val title = sObj["canonical_title"]?.jsonPrimitive?.contentOrNull ?: "Song ${idx + 1}"
        val approx = sObj["approx_duration_sec"]?.jsonPrimitive?.intOrNull ?: 0
        val versObj = sObj["versions"]?.jsonObject ?: buildJsonObject {}
        val versMap = LinkedHashMap<String, WizardSongSlot>()
        versObj.forEach { (lang, vEl) ->
            val v = vEl.jsonObject
            val vTitle = v["title"]?.jsonPrimitive?.contentOrNull ?: title
            val jioId = v["id"]?.jsonPrimitive?.contentOrNull ?: ""
            val ytId = v["yt_id"]?.jsonPrimitive?.contentOrNull ?: ""
            val dur = v["duration_sec"]?.jsonPrimitive?.intOrNull ?: approx
            val singers = v["singers"]?.jsonPrimitive?.contentOrNull ?: ""
            val cover = v["cover_url"]?.jsonPrimitive?.contentOrNull ?: ""
            val fs = FetchedSong(
                title = vTitle,
                singers = singers,
                durationSec = dur,
                jioSaavnId = jioId,
                ytId = ytId,
                coverUrl = cover,
            )
            versMap[lang] = WizardSongSlot(
                jio = if (jioId.isNotBlank() || ytId.isBlank()) fs else null,
                ytm = if (ytId.isNotBlank()) fs else null,
            )
        }
        WizardSongGroup(
            id = (idx + 1).toLong(),
            canonicalTitle = title,
            approxDurationSec = approx,
            versions = versMap,
        )
    }
    return ReapplyDraft(movie, year, dir, phoneUrl, wideUrl, tvPos, groups)
}

private fun extractCleanMovieTitle(raw: String): String {
    val fromMatch = Regex("""(?:From\s*["“']([^"”']+)["”']|From\s+([^)\]-]+))""", RegexOption.IGNORE_CASE).find(raw)
    val extracted = fromMatch?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }?.trim()
    val base = if (!extracted.isNullOrBlank()) extracted else raw
    return base
        .replace(Regex("""\s*\((?:Original\s+(?:Motion\s+Picture\s+)?Soundtrack|Soundtrack|Hindi|Tamil|Telugu|Kannada|Malayalam|Marathi|Bengali|Punjabi|Motion\s+Picture)[^)]*\)""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*-\s*(?:Hindi|Tamil|Telugu|Kannada|Malayalam|Single)$""", RegexOption.IGNORE_CASE), "")
        .trim()
}

fun prefillSelectedAlbumsFromMovie(m: MovieEntry): List<SelectedAlbumEntry> {
    val fallbackPoster = m.artwork?.phoneCoverUrl?.takeIf { it.isNotBlank() }
    val realSaavnByLang = mutableMapOf<String, String>()
    val realYtmByLang = mutableMapOf<String, String>()
    m.songs.forEach { s ->
        s.versions.forEach { (lang, v) ->
            val l = lang.lowercase()
            if (v.albumId.isNotBlank() && l !in realSaavnByLang) realSaavnByLang[l] = v.albumId
            if (v.ytAlbumId.isNotBlank() && l !in realYtmByLang) realYtmByLang[l] = v.ytAlbumId
        }
    }

    data class AlbumAcc(
        val id: String,
        val source: String,
        val title: String,
        val language: String,
        val imageUrl: String,
        val songs: MutableList<FetchedSong> = mutableListOf(),
    )
    val accMap = linkedMapOf<String, AlbumAcc>()

    m.songs.forEach { s ->
        s.versions.forEach { (lang, v) ->
            val l = lang.lowercase()
            val albTitle = v.album.ifBlank { m.movie }
            val cover = v.coverUrl.ifBlank { m.artwork?.phoneCoversByLang?.get(l) ?: fallbackPoster ?: "" }
            val fs = FetchedSong(
                title = v.title.ifBlank { s.canonicalTitle },
                singers = v.singers,
                durationSec = if (v.durationSec > 0) v.durationSec else s.approxDurationSec,
                language = l,
                jioSaavnId = v.id,
                ytId = v.ytId,
                coverUrl = cover,
                album = albTitle,
                albumId = v.albumId,
                ytAlbumId = v.ytAlbumId,
            )
            if (v.id.isNotBlank() || v.albumId.isNotBlank()) {
                val sid = v.albumId.ifBlank { realSaavnByLang[l] ?: "db-saavn-$l-${albTitle.lowercase()}" }
                val acc = accMap.getOrPut("saavn:$l:$sid") {
                    AlbumAcc(sid, "saavn", albTitle, l, cover)
                }
                acc.songs += fs
            }
            if (v.ytId.isNotBlank() || v.ytAlbumId.isNotBlank()) {
                val yid = v.ytAlbumId.ifBlank { realYtmByLang[l] ?: "db-ytm-$l-${albTitle.lowercase()}" }
                val acc = accMap.getOrPut("ytm:$l:$yid") {
                    AlbumAcc(yid, "ytm", albTitle, l, cover)
                }
                acc.songs += fs
            }
        }
    }

    return accMap.values.map { acc ->
        SelectedAlbumEntry(
            id = acc.id,
            source = acc.source,
            title = acc.title,
            language = acc.language,
            year = m.year.takeIf { it > 0 },
            imageUrl = acc.imageUrl,
            album = FetchedAlbum(
                title = acc.title,
                language = acc.language,
                year = m.year.takeIf { it > 0 },
                imageUrl = acc.imageUrl,
                songs = acc.songs,
            ),
        )
    }
}

fun movieEntryToDraft(m: MovieEntry): ReapplyDraft {
    val groups = m.songs.mapIndexed { idx, s ->
        val versMap = LinkedHashMap<String, WizardSongSlot>()
        s.versions.forEach { (lang, v) ->
            val fs = FetchedSong(
                title = v.title.ifBlank { s.canonicalTitle },
                singers = v.singers,
                durationSec = if (v.durationSec > 0) v.durationSec else s.approxDurationSec,
                jioSaavnId = v.id,
                ytId = v.ytId,
                coverUrl = v.coverUrl,
                album = v.album,
                albumId = v.albumId,
                ytAlbumId = v.ytAlbumId,
            )
            versMap[lang] = WizardSongSlot(
                jio = if (v.id.isNotBlank() || v.ytId.isBlank()) fs else null,
                ytm = if (v.ytId.isNotBlank()) fs else null,
            )
        }
        WizardSongGroup(
            id = (idx + 1).toLong(),
            canonicalTitle = s.canonicalTitle,
            approxDurationSec = s.approxDurationSec,
            versions = versMap,
        )
    }
    return ReapplyDraft(
        movieName = m.movie,
        yearStr = if (m.year > 0) m.year.toString() else "",
        musicDir = m.musicDirector,
        phoneUrl = m.artwork?.phoneCoverUrl ?: "",
        wideUrl = m.artwork?.tvWideUrl ?: "",
        tvPosition = m.artwork?.tvPosition?.ifBlank { "center" } ?: "center",
        songGroups = groups,
    )
}

@Composable
fun AddMovieWizardOverlay(
    step: AddWizardStep,
    selectedAlbums: List<SelectedAlbumEntry>,
    reapplyIssue: UserContribution? = null,
    existingMovies: List<MovieEntry> = emptyList(),
    confirmedTmdbDetail: TmdbMovieDetail? = null,
    prefillDbMovie: MovieEntry? = null,
    onUpdateAlbums: (List<SelectedAlbumEntry>) -> Unit,
    onStepChange: (AddWizardStep) -> Unit,
    onClose: () -> Unit,
    onSubmitIssue: (title: String, body: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val reapplyDraft = remember(reapplyIssue?.number, prefillDbMovie?.movieSlug) {
        reapplyIssue?.let { parseReapplyIssue(it.body) } ?: prefillDbMovie?.let { movieEntryToDraft(it) }
    }
    var songGroups by remember(selectedAlbums.size, reapplyIssue?.number, prefillDbMovie?.movieSlug) {
        val base = reapplyDraft?.songGroups
        val initial = if (base != null) {
            val extraSingles = selectedAlbums.filter { it.album.songs.size == 1 }
            mergeSingleAlbumsIntoGroups(base, extraSingles)
        } else {
            buildAutoSongGroups(selectedAlbums)
        }
        mutableStateOf(initial)
    }
    var beatResults by remember { mutableStateOf<Map<String, BeatMatchResult>>(emptyMap()) }
    var playingKey by remember { mutableStateOf<String?>(null) }
    var loadingPlayKey by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { BeatMatcher.stopPlayback() }
    }

    var movieName by remember(selectedAlbums, reapplyIssue?.number, confirmedTmdbDetail?.tmdbId, prefillDbMovie?.movieSlug) {
        mutableStateOf(
            reapplyDraft?.movieName
                ?: confirmedTmdbDetail?.title?.takeIf { it.isNotBlank() }
                ?: extractCleanMovieTitle(selectedAlbums.firstOrNull()?.title ?: "")
        )
    }
    var yearStr by remember(selectedAlbums, reapplyIssue?.number, confirmedTmdbDetail?.tmdbId, prefillDbMovie?.movieSlug) {
        mutableStateOf(
            reapplyDraft?.yearStr
                ?: confirmedTmdbDetail?.year?.toString()
                ?: selectedAlbums.firstOrNull()?.year?.toString()
                ?: ""
        )
    }
    var musicDir by remember(selectedAlbums, reapplyIssue?.number, confirmedTmdbDetail?.tmdbId, prefillDbMovie?.movieSlug) {
        mutableStateOf(
            reapplyDraft?.musicDir
                ?: confirmedTmdbDetail?.musicDirector?.takeIf { it.isNotBlank() }
                ?: selectedAlbums.firstOrNull { it.album.musicDirector.isNotBlank() }?.album?.musicDirector
                ?: ""
        )
    }
    var phoneUrl by remember(reapplyIssue?.number, confirmedTmdbDetail?.tmdbId, prefillDbMovie?.movieSlug) {
        mutableStateOf(reapplyDraft?.phoneUrl ?: confirmedTmdbDetail?.posters?.firstOrNull() ?: "")
    }
    var wideUrl by remember(reapplyIssue?.number, confirmedTmdbDetail?.tmdbId, prefillDbMovie?.movieSlug) {
        mutableStateOf(reapplyDraft?.wideUrl ?: confirmedTmdbDetail?.backdrops?.firstOrNull() ?: "")
    }
    var tvPosition by remember(reapplyIssue?.number, prefillDbMovie?.movieSlug) { mutableStateOf(reapplyDraft?.tvPosition ?: "center") }
    var alignStatusMsg by remember { mutableStateOf<String?>(null) }
    var showTmdbWebView by remember { mutableStateOf(false) }
    var hasOpenedTmdb by remember { mutableStateOf(false) }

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
                                AddWizardStep.ARRANGE -> if (reapplyIssue != null) onClose() else onStepChange(AddWizardStep.SEARCH)
                                AddWizardStep.BEAT_CHECK -> onStepChange(AddWizardStep.ARRANGE)
                                AddWizardStep.ARTWORK -> onStepChange(AddWizardStep.ARRANGE)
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
                        if (reapplyIssue == null) {
                            StepPill("1. Albums", step == AddWizardStep.SEARCH, done = step != AddWizardStep.SEARCH)
                            StepPill("2. Arrange", step == AddWizardStep.ARRANGE, done = step == AddWizardStep.ARTWORK)
                            StepPill("3. Cinema Preview", step == AddWizardStep.ARTWORK, done = false)
                        } else {
                            StepPill("↻ Fix Issue #${reapplyIssue.number}", step == AddWizardStep.ARRANGE, done = step == AddWizardStep.ARTWORK)
                            StepPill("Cinema Preview & Reapply", step == AddWizardStep.ARTWORK, done = false)
                        }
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
                        var autoFinding by remember { mutableStateOf(false) }
                        var autoFindStatus by remember { mutableStateOf<String?>(null) }
                        var singleLangHiddenIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
                        val langPairs = remember(selectedAlbums) {
                            val keys = computeAlbumPairKeys(selectedAlbums)
                            selectedAlbums.groupBy { keys[it.id] ?: it.language.lowercase().ifBlank { "hindi" } }
                        }
                        LaunchedEffect(prefillDbMovie?.movieSlug) {
                            val needCovers = selectedAlbums.filter {
                                !it.id.startsWith("db-") && (it.imageUrl.isBlank() || it.imageUrl.contains("tmdb.org"))
                            }
                            if (needCovers.isEmpty()) return@LaunchedEffect
                            val fetched = coroutineScope {
                                needCovers.map { sel ->
                                    async {
                                        val alb = runCatching {
                                            if (sel.source == "saavn") SoundtrackApi.getJioSaavnAlbum(sel.id)
                                            else SoundtrackApi.getYtmAlbum(sel.id)
                                        }.getOrNull()
                                        sel.id to alb
                                    }
                                }.map { it.await() }.toMap()
                            }
                            val updated = selectedAlbums.map { sel ->
                                val alb = fetched[sel.id]
                                val img = alb?.imageUrl?.takeIf { it.isNotBlank() }
                                if (img != null) sel.copy(imageUrl = img, title = alb.title.ifBlank { sel.title }) else sel
                            }
                            if (updated != selectedAlbums) {
                                onUpdateAlbums(updated)
                            }
                        }
                        val orderedLangs = remember(langPairs, songGroups) {
                            val nonSinglePairs = langPairs.entries
                                .filterNot { (_, entries) -> entries.all { it.album.songs.size == 1 } }
                                .map { it.key }
                            (nonSinglePairs + songGroups.flatMap { g -> g.versions.keys.map { it.substringBefore("#") } }).distinct()
                        }
                        val hasMissingAlbumsOrTracks = remember(langPairs, songGroups, orderedLangs) {
                            langPairs.values.any { entries ->
                                entries.none { it.source == "saavn" } || entries.none { it.source == "ytm" }
                            } || songGroups.any { g ->
                                orderedLangs.any { l -> g.versions.keys.none { it.substringBefore("#") == l } } ||
                                    g.versions.values.any { it.jio == null || it.ytm == null }
                            }
                        }
                        val singleLangGroupCount = remember(songGroups) {
                            songGroups.count { g ->
                                g.versions.values.count { it.jio != null || it.ytm != null } == 1
                            }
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
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Language Album Pairs (${langPairs.size})", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                    if (hasMissingAlbumsOrTracks) {
                                        GlassButton(
                                            text = if (autoFinding) "Auto-Finding..." else "⚡ Auto-Find Missing",
                                            onClick = {
                                                if (autoFinding) return@GlassButton
                                                scope.launch {
                                                    autoFinding = true
                                                    autoFindStatus = "Searching missing albums..."
                                                    var pairedAlbumsCount = 0
                                                    var filledTracksCount = 0
                                                    try {
                                                        var curAlbums = selectedAlbums.toMutableList()
                                                        val curKeys = computeAlbumPairKeys(curAlbums)
                                                        val curPairs = curAlbums.groupBy { curKeys[it.id] ?: it.language.lowercase().ifBlank { "hindi" } }
                                                        for ((pairLang, entries) in curPairs) {
                                                            val jio = entries.firstOrNull { it.source == "saavn" }
                                                            val ytm = entries.firstOrNull { it.source == "ytm" }
                                                            val cleanLang = pairLang.substringBefore(" ").substringBefore("#").trim()
                                                            if (jio != null && ytm == null) {
                                                                val q = "${jio.title} ${jio.year ?: ""} $cleanLang".trim()
                                                                val candidates = runCatching { SoundtrackApi.searchYtmAlbumsPaged(q, null).items.take(4) }.getOrDefault(emptyList())
                                                                var bestCand: SelectedAlbumEntry? = null
                                                                var bestScore = Int.MIN_VALUE
                                                                for (cand in candidates) {
                                                                    if (curAlbums.any { it.id == cand.id }) continue
                                                                    val alb = runCatching { SoundtrackApi.getYtmAlbum(cand.id) }.getOrNull() ?: continue
                                                                    val sel = SelectedAlbumEntry(cand.id, "ytm", alb.title.ifBlank { cand.title }, cleanLang, alb.year ?: cand.year, alb.imageUrl.ifBlank { cand.image }, alb)
                                                                    val sc = albumMatchScore(jio, sel)
                                                                    if (sc > bestScore) {
                                                                        bestScore = sc
                                                                        bestCand = sel
                                                                    }
                                                                }
                                                                if (bestCand != null && bestScore >= 40) {
                                                                    curAlbums.add(bestCand)
                                                                    pairedAlbumsCount++
                                                                }
                                                            } else if (ytm != null && jio == null) {
                                                                val q = "${ytm.title} ${ytm.year ?: ""} $cleanLang".trim()
                                                                val candidates = runCatching { SoundtrackApi.searchJioSaavnAlbumsPaged(q, 1).items.take(4) }.getOrDefault(emptyList())
                                                                var bestCand: SelectedAlbumEntry? = null
                                                                var bestScore = Int.MIN_VALUE
                                                                for (cand in candidates) {
                                                                    if (curAlbums.any { it.id == cand.id }) continue
                                                                    val alb = runCatching { SoundtrackApi.getJioSaavnAlbum(cand.id) }.getOrNull() ?: continue
                                                                    val sel = SelectedAlbumEntry(cand.id, "saavn", alb.title.ifBlank { cand.title }, cleanLang, alb.year ?: cand.year, alb.imageUrl.ifBlank { cand.image }, alb)
                                                                    val sc = albumMatchScore(sel, ytm)
                                                                    if (sc > bestScore) {
                                                                        bestScore = sc
                                                                        bestCand = sel
                                                                    }
                                                                }
                                                                if (bestCand != null && bestScore >= 40) {
                                                                    curAlbums.add(bestCand)
                                                                    pairedAlbumsCount++
                                                                }
                                                            }
                                                        }
                                                        if (pairedAlbumsCount > 0) {
                                                            onUpdateAlbums(curAlbums)
                                                            songGroups = buildAutoSongGroups(curAlbums)
                                                        }

                                                        autoFindStatus = "Checking missing tracks..."
                                                        val movieHint = movieName.ifBlank { confirmedTmdbDetail?.title ?: "" }
                                                        val updatedGroups = songGroups.map { g ->
                                                            var changed = false
                                                            val newVers = LinkedHashMap(g.versions)
                                                            for (l in orderedLangs) {
                                                                val existingKey = newVers.keys.firstOrNull { it.substringBefore("#") == l }
                                                                val slot = existingKey?.let { newVers[it] }
                                                                val ref = slot?.jio ?: slot?.ytm ?: g.versions.values.firstOrNull()?.toFetchedSong()
                                                                val cleanTitle = cleanSongTitle(ref?.title ?: g.canonicalTitle).ifBlank { g.canonicalTitle }
                                                                val dur = (ref?.durationSec ?: 0).takeIf { it > 0 } ?: g.approxDurationSec
                                                                val singersRef = ref?.singers ?: ""

                                                                if (slot == null) {
                                                                    val q = "$cleanTitle $movieHint $l".trim()
                                                                    val (jioCands, ytmCands) = coroutineScope {
                                                                        val jD = async { runCatching { SoundtrackApi.searchJioSaavnSongs(q) }.getOrDefault(emptyList()) }
                                                                        val yD = async { runCatching { SoundtrackApi.searchYtmSongs(q) }.getOrDefault(emptyList()) }
                                                                        jD.await() to yD.await()
                                                                    }
                                                                    val bestJ = jioCands
                                                                        .map { it to songCleanMatchScore(cleanTitle, dur, singersRef, it.title, it.durationSec, it.singers) }
                                                                        .filter { (cand, sc) -> sc >= 55 && (cand.language.isBlank() || cand.language.equals(l, true)) && (dur <= 0 || cand.durationSec <= 0 || abs(cand.durationSec - dur) <= 4) }
                                                                        .maxByOrNull { it.second }?.first
                                                                    val bestY = ytmCands
                                                                        .map { it to songCleanMatchScore(cleanTitle, dur, singersRef, it.title, it.durationSec, it.singers) }
                                                                        .filter { (cand, sc) -> sc >= 55 && (dur <= 0 || cand.durationSec <= 0 || abs(cand.durationSec - dur) <= 4) }
                                                                        .maxByOrNull { it.second }?.first
                                                                    if (bestJ != null || bestY != null) {
                                                                        newVers[l] = WizardSongSlot(jio = bestJ, ytm = bestY)
                                                                        filledTracksCount++
                                                                        changed = true
                                                                    }
                                                                } else if (slot.jio != null && slot.ytm == null) {
                                                                    val q = "$cleanTitle $movieHint $l".trim()
                                                                    val cands = runCatching { SoundtrackApi.searchYtmSongs(q) }.getOrDefault(emptyList())
                                                                    val best = cands
                                                                        .map { it to songCleanMatchScore(cleanTitle, dur, singersRef, it.title, it.durationSec, it.singers) }
                                                                        .filter { (cand, sc) -> sc >= 55 && (dur <= 0 || cand.durationSec <= 0 || abs(cand.durationSec - dur) <= 4) }
                                                                        .maxByOrNull { it.second }?.first
                                                                    if (best != null) {
                                                                        newVers[existingKey] = slot.copy(ytm = best)
                                                                        filledTracksCount++
                                                                        changed = true
                                                                    }
                                                                } else if (slot.ytm != null && slot.jio == null) {
                                                                    val q = "$cleanTitle $movieHint $l".trim()
                                                                    val cands = runCatching { SoundtrackApi.searchJioSaavnSongs(q) }.getOrDefault(emptyList())
                                                                    val best = cands
                                                                        .map { it to songCleanMatchScore(cleanTitle, dur, singersRef, it.title, it.durationSec, it.singers) }
                                                                        .filter { (cand, sc) -> sc >= 55 && (cand.language.isBlank() || cand.language.equals(l, true)) && (dur <= 0 || cand.durationSec <= 0 || abs(cand.durationSec - dur) <= 4) }
                                                                        .maxByOrNull { it.second }?.first
                                                                    if (best != null) {
                                                                        newVers[existingKey] = slot.copy(jio = best)
                                                                        filledTracksCount++
                                                                        changed = true
                                                                    }
                                                                }
                                                            }
                                                            if (changed) g.copy(versions = newVers) else g
                                                        }
                                                        songGroups = updatedGroups
                                                        autoFindStatus = "Done: +$pairedAlbumsCount albums, +$filledTracksCount tracks"
                                                    } finally {
                                                        autoFinding = false
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                                if (arrangePlayError != null) {
                                    Text("⚠ $arrangePlayError", color = AppColors.DangerText, fontSize = 12.sp)
                                } else if (autoFindStatus != null) {
                                    Text(autoFindStatus!!, color = Color(0xFF4ADE80), fontSize = 12.sp, fontWeight = FontWeight.Medium)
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
                                        val isSingleCard = entries.all { it.album.songs.size == 1 }
                                        val baseLangLabel = lang.substringBefore(" (").substringBefore(" #").uppercase()
                                        val cardAlbumTitle = cleanSongTitle(jio?.title ?: ytm?.title ?: "").ifBlank { jio?.title ?: ytm?.title ?: "" }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = if (isSingleCard) "$baseLangLabel · SINGLE" else lang.uppercase(),
                                                    color = Color.White,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                            Text(
                                                text = if (isComplete) "✓ Paired (JioSaavn + YTM)" else if (jio == null) "⚠ JioSaavn Missing" else "⚠ YT Music Missing",
                                                color = if (isComplete) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        if (cardAlbumTitle.isNotBlank()) {
                                            Text(
                                                text = cardAlbumTitle,
                                                color = Color(0xFFD6E0FF),
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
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

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Auto-Grouped Songs (${songGroups.size})", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                if (singleLangGroupCount > 0) {
                                    GlassButton(
                                        text = "Remove Single-Lang ($singleLangGroupCount)",
                                        onClick = {
                                            songGroups = songGroups.filterNot { g ->
                                                g.versions.values.count { it.jio != null || it.ytm != null } == 1
                                            }
                                        },
                                    )
                                }
                            }
                            songGroups.forEachIndexed { gIdx, g ->
                                val activeLangCount = g.versions.values.count { it.jio != null || it.ytm != null }
                                val hideMissingForSingle = activeLangCount == 1 && g.id in singleLangHiddenIds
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
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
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
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            if (activeLangCount == 1) {
                                                SelectableChip("Single-Lang", hideMissingForSingle) {
                                                    singleLangHiddenIds = if (hideMissingForSingle) singleLangHiddenIds - g.id else singleLangHiddenIds + g.id
                                                }
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(Color(0x28EF4444))
                                                    .border(1.dp, Color(0x66EF4444), RoundedCornerShape(999.dp))
                                                    .pointerHoverIcon(PointerIcon.Hand)
                                                    .clickable { songGroups = songGroups.filterNot { it.id == g.id } }
                                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                            ) {
                                                Text("✕ Remove", color = AppColors.DangerText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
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
                                                if (hideMissingForSingle) return@forEach
                                                var addMenuOpen by remember(g.id, lang) { mutableStateOf(false) }
                                                var searchingMissing by remember(g.id, lang) { mutableStateOf(false) }
                                                var manualJioHits by remember(g.id, lang) { mutableStateOf<List<FetchedSong>>(emptyList()) }
                                                var manualYtmHits by remember(g.id, lang) { mutableStateOf<List<FetchedSong>>(emptyList()) }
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
                                                            Text(
                                                                if (searchingMissing) "Searching..." else "Missing track",
                                                                color = Color(0xFFFBBF24),
                                                                fontSize = 12.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                            )
                                                        }
                                                        Box(
                                                            modifier = Modifier
                                                                .size(26.dp)
                                                                .clip(CircleShape)
                                                                .background(Color(0x33F59E0B))
                                                                .border(1.dp, Color(0x99F59E0B), CircleShape)
                                                                .pointerHoverIcon(PointerIcon.Hand)
                                                                .clickable {
                                                                    if (searchingMissing) return@clickable
                                                                    scope.launch {
                                                                        searchingMissing = true
                                                                        try {
                                                                            val movieHint = movieName.ifBlank { confirmedTmdbDetail?.title ?: "" }
                                                                            val ref = g.versions.values.firstOrNull()?.toFetchedSong()
                                                                            val cleanTitle = cleanSongTitle(ref?.title ?: g.canonicalTitle).ifBlank { g.canonicalTitle }
                                                                            val dur = (ref?.durationSec ?: 0).takeIf { it > 0 } ?: g.approxDurationSec
                                                                            val q = "$cleanTitle $movieHint $lang".trim()
                                                                            val (jRes, yRes) = coroutineScope {
                                                                                val jD = async { runCatching { SoundtrackApi.searchJioSaavnSongs(q) }.getOrDefault(emptyList()) }
                                                                                val yD = async { runCatching { SoundtrackApi.searchYtmSongs(q) }.getOrDefault(emptyList()) }
                                                                                jD.await() to yD.await()
                                                                            }
                                                                            manualJioHits = jRes
                                                                            manualYtmHits = yRes
                                                                            val bestJ = jRes
                                                                                .map { it to songCleanMatchScore(cleanTitle, dur, ref?.singers ?: "", it.title, it.durationSec, it.singers) }
                                                                                .filter { (cand, sc) -> sc >= 55 && (cand.language.isBlank() || cand.language.equals(lang, true)) && (dur <= 0 || cand.durationSec <= 0 || abs(cand.durationSec - dur) <= 4) }
                                                                                .maxByOrNull { it.second }?.first
                                                                            val bestY = yRes
                                                                                .map { it to songCleanMatchScore(cleanTitle, dur, ref?.singers ?: "", it.title, it.durationSec, it.singers) }
                                                                                .filter { (cand, sc) -> sc >= 55 && (dur <= 0 || cand.durationSec <= 0 || abs(cand.durationSec - dur) <= 4) }
                                                                                .maxByOrNull { it.second }?.first
                                                                            if (bestJ != null || bestY != null) {
                                                                                val mut = songGroups.toMutableList()
                                                                                val newVers = LinkedHashMap(g.versions)
                                                                                newVers[lang] = WizardSongSlot(jio = bestJ, ytm = bestY)
                                                                                mut[gIdx] = g.copy(versions = newVers)
                                                                                songGroups = mut
                                                                            } else {
                                                                                addMenuOpen = true
                                                                            }
                                                                        } finally {
                                                                            searchingMissing = false
                                                                        }
                                                                    }
                                                                },
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            if (searchingMissing) {
                                                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color(0xFFFBBF24))
                                                            } else {
                                                                Text("+", color = Color(0xFFFBBF24), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                                            }
                                                        }
                                                    }
                                                    DropdownMenu(
                                                        expanded = addMenuOpen,
                                                        onDismissRequest = { addMenuOpen = false },
                                                        modifier = Modifier.background(Color(0xFF141524)),
                                                    ) {
                                                        if (manualJioHits.isNotEmpty() || manualYtmHits.isNotEmpty()) {
                                                            manualJioHits.take(4).forEach { hit ->
                                                                DropdownMenuItem(
                                                                    text = { Text("JIO: ${hit.title} (${fmtDur(hit.durationSec)})", color = Color(0xFF34D399), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                                    onClick = {
                                                                        addMenuOpen = false
                                                                        val mut = songGroups.toMutableList()
                                                                        val newVers = LinkedHashMap(g.versions)
                                                                        val cur = newVers[lang] ?: WizardSongSlot()
                                                                        newVers[lang] = cur.copy(jio = hit)
                                                                        mut[gIdx] = g.copy(versions = newVers)
                                                                        songGroups = mut
                                                                    },
                                                                )
                                                            }
                                                            manualYtmHits.take(4).forEach { hit ->
                                                                DropdownMenuItem(
                                                                    text = { Text("YTM: ${hit.title} (${fmtDur(hit.durationSec)})", color = Color(0xFFF87171), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                                    onClick = {
                                                                        addMenuOpen = false
                                                                        val mut = songGroups.toMutableList()
                                                                        val newVers = LinkedHashMap(g.versions)
                                                                        val cur = newVers[lang] ?: WizardSongSlot()
                                                                        newVers[lang] = cur.copy(ytm = hit)
                                                                        mut[gIdx] = g.copy(versions = newVers)
                                                                        songGroups = mut
                                                                    },
                                                                )
                                                            }
                                                        }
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
                                                    val trackRows = buildList {
                                                        add("JIO" to slot.jio)
                                                        add("YTM" to slot.ytm)
                                                        slot.altJio.forEachIndexed { ai, a -> add("JIO · ${ai + 2}" to a) }
                                                        slot.altYtm.forEachIndexed { ai, a -> add("YTM · ${ai + 2}" to a) }
                                                    }
                                                    trackRows.forEach { (srcTag, track) ->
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
                                                                    color = if (srcTag.startsWith("JIO")) Color(0xFF34D399) else Color(0xFFF87171),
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
                                    BeatMatcher.stopPlayback()
                                    onStepChange(AddWizardStep.ARTWORK)
                                },
                                enabled = songGroups.isNotEmpty(),
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Accent2),
                            ) {
                                Text("Next: Cinema Preview →", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    AddWizardStep.BEAT_CHECK -> {
                        // Beat verification runs on GitHub Actions
                    }

                    AddWizardStep.ARTWORK -> {
                        val slug = movieName.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "movie" }
                        val yr = yearStr.trim().toIntOrNull()
                        val langs = remember(songGroups) { songGroups.flatMap { g -> g.versions.keys.map { it.substringBefore("#") } }.distinct() }
                        val draftMovie = remember(songGroups, prefillDbMovie?.movieSlug) {
                            val existingBySlug = prefillDbMovie?.songs?.associateBy { it.slug }.orEmpty()
                            MovieEntry(
                                movie = movieName.ifBlank { "New Movie" },
                                year = yr ?: 0,
                                musicDirector = musicDir,
                                movieSlug = slug,
                                languages = langs,
                                tmdbId = confirmedTmdbDetail?.tmdbId ?: prefillDbMovie?.tmdbId,
                                artwork = Artwork(
                                    phoneCoverUrl = phoneUrl,
                                    tvWideUrl = wideUrl,
                                    tvPosition = tvPosition,
                                    phoneCoversByLang = prefillDbMovie?.artwork?.phoneCoversByLang ?: emptyMap(),
                                    tvWideByLang = prefillDbMovie?.artwork?.tvWideByLang ?: emptyMap(),
                                ),
                                songs = songGroups.map { g ->
                                    val sSlug = g.canonicalTitle.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                                    val origSong = existingBySlug[sSlug]
                                    val verMap = LinkedHashMap<String, SongVersion>()
                                    g.versions.forEach { (k, slot) ->
                                        val l = k.substringBefore("#")
                                        val v = slot.toFetchedSong() ?: return@forEach
                                        val origVer = origSong?.versions?.get(l)
                                        verMap[l] = SongVersion(
                                            title = v.title,
                                            id = v.jioSaavnId.removePrefix("jio_"),
                                            ytId = v.ytId,
                                            altIds = (slot.altJio.map { it.jioSaavnId.removePrefix("jio_") }.filter { it.isNotBlank() } + (origVer?.altIds ?: emptyList())).distinct(),
                                            altYtIds = (slot.altYtm.map { it.ytId }.filter { it.isNotBlank() } + (origVer?.altYtIds ?: emptyList())).distinct(),
                                            durationSec = v.durationSec,
                                            singers = v.singers,
                                            album = v.album.ifBlank { origVer?.album ?: "" },
                                            albumId = v.albumId.ifBlank { origVer?.albumId ?: "" },
                                            ytAlbumId = v.ytAlbumId.ifBlank { origVer?.ytAlbumId ?: "" },
                                            coverUrl = v.coverUrl.ifBlank { origVer?.coverUrl ?: "" },
                                            tvWideUrl = origVer?.tvWideUrl ?: "",
                                            tvPosition = origVer?.tvPosition ?: "",
                                        )
                                    }
                                    SongEntry(
                                        canonicalTitle = g.canonicalTitle,
                                        approxDurationSec = g.approxDurationSec,
                                        slug = sSlug,
                                        tvWideUrl = origSong?.tvWideUrl ?: "",
                                        tvPosition = origSong?.tvPosition?.ifBlank { "center" } ?: "center",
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
                                        Text("MOVIE (EDIT OR PICK EXISTING)", color = AppColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        var tmdbHits by remember { mutableStateOf<List<TmdbMovieItem>>(emptyList()) }
                                        var tmdbSearching by remember { mutableStateOf(false) }
                                        OutlinedTextField(
                                            value = movieName,
                                            onValueChange = { movieName = it },
                                            singleLine = true,
                                            placeholder = { Text("Movie name", color = AppColors.Muted, fontSize = 12.5.sp) },
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedTextColor = Color.White,
                                                unfocusedTextColor = Color.White,
                                                focusedBorderColor = AppColors.Accent2,
                                                unfocusedBorderColor = AppColors.BorderSoft,
                                            ),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            GlassButton(
                                                text = if (tmdbSearching) "Searching..." else "Search TMDB",
                                                onClick = {
                                                    if (!tmdbSearching && movieName.trim().length >= 2) {
                                                        tmdbSearching = true
                                                        scope.launch {
                                                            tmdbHits = runCatching { SoundtrackApi.searchTmdbMovies(movieName) }.getOrDefault(emptyList())
                                                            tmdbSearching = false
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                        if (tmdbHits.isNotEmpty()) {
                                            tmdbHits.take(4).forEach { tm ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(Color(0x28F59E0B))
                                                        .border(1.dp, Color(0x55F59E0B), RoundedCornerShape(8.dp))
                                                        .clickable {
                                                            movieName = tm.title
                                                            tm.year?.let { yearStr = it.toString() }
                                                            tmdbHits = emptyList()
                                                            scope.launch {
                                                                val det = runCatching { SoundtrackApi.getTmdbMovieDetail(tm.tmdbId) }.getOrNull()
                                                                if (det != null) {
                                                                    if (det.title.isNotBlank()) movieName = det.title
                                                                    det.year?.let { yearStr = it.toString() }
                                                                    if (det.musicDirector.isNotBlank()) musicDir = det.musicDirector
                                                                    det.posters.firstOrNull()?.let { if (phoneUrl.isBlank()) phoneUrl = it }
                                                                    det.backdrops.firstOrNull()?.let { if (wideUrl.isBlank()) wideUrl = it }
                                                                }
                                                            }
                                                        }
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                ) {
                                                    Text(
                                                        "TMDB: ${tm.title}${if (tm.year != null) " (${tm.year})" else ""}",
                                                        color = Color(0xFFFDE68A),
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                        val matchingExisting = remember(movieName, existingMovies) {
                                            val q = movieName.trim().lowercase()
                                            if (q.length < 2) emptyList()
                                            else existingMovies.filter { it.movie.lowercase().contains(q) }.take(4)
                                        }
                                        if (matchingExisting.isNotEmpty()) {
                                            matchingExisting.forEach { ex ->
                                                val isExact = ex.movie.equals(movieName.trim(), ignoreCase = true)
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(if (isExact) Color(0x334ADE80) else Color(0x226C8CFF))
                                                        .border(1.dp, if (isExact) Color(0x664ADE80) else Color(0x446C8CFF), RoundedCornerShape(8.dp))
                                                        .clickable {
                                                            movieName = ex.movie
                                                            if (ex.year > 0) yearStr = ex.year.toString()
                                                            if (ex.musicDirector.isNotBlank()) musicDir = ex.musicDirector
                                                            ex.artwork?.phoneCoverUrl?.takeIf { it.isNotBlank() }?.let { phoneUrl = it }
                                                            ex.artwork?.tvWideUrl?.takeIf { it.isNotBlank() }?.let { wideUrl = it }
                                                            ex.artwork?.tvPosition?.takeIf { it.isNotBlank() }?.let { tvPosition = it }
                                                        }
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        if (isExact) "✓ Merging into: ${ex.movie} (${ex.year})" else "↪ Merge into: ${ex.movie} (${ex.year})",
                                                        color = if (isExact) Color(0xFF4ADE80) else Color(0xFFD6E0FF),
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                        Text("YEAR", color = AppColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        OutlinedTextField(
                                            value = yearStr,
                                            onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) yearStr = it },
                                            singleLine = true,
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedTextColor = Color.White,
                                                unfocusedTextColor = Color.White,
                                                focusedBorderColor = AppColors.Accent2,
                                                unfocusedBorderColor = AppColors.BorderSoft,
                                            ),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Text("MUSIC DIRECTOR", color = AppColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        OutlinedTextField(
                                            value = musicDir,
                                            onValueChange = { musicDir = it },
                                            singleLine = true,
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedTextColor = Color.White,
                                                unfocusedTextColor = Color.White,
                                                focusedBorderColor = AppColors.Accent2,
                                                unfocusedBorderColor = AppColors.BorderSoft,
                                            ),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    Text("✓ ${songGroups.size} Songs · GitHub Beat Check on submit", color = Color(0xFF4ADE80), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    if (reapplyIssue != null && reapplyIssue.failReason.isNotBlank()) {
                                        Text("✕ Failed before: ${reapplyIssue.failReason}", color = AppColors.DangerText, fontSize = 11.5.sp)
                                    }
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
                                            val tid = confirmedTmdbDetail?.tmdbId ?: prefillDbMovie?.tmdbId
                                            if (tid != null) put("tmdb_id", tid)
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
                                                                    if (v.id.isNotBlank()) put("id", v.id.removePrefix("jio_"))
                                                                    if (v.ytId.isNotBlank()) put("yt_id", v.ytId)
                                                                    if (v.altIds.isNotEmpty()) putJsonArray("alt_ids") { v.altIds.forEach { add(it.removePrefix("jio_")) } }
                                                                    if (v.altYtIds.isNotEmpty()) putJsonArray("alt_yt_ids") { v.altYtIds.forEach { add(it) } }
                                                                    if (v.durationSec > 0) put("duration_sec", v.durationSec)
                                                                    if (v.singers.isNotBlank()) put("singers", v.singers)
                                                                    if (v.album.isNotBlank()) put("album", v.album)
                                                                    if (v.albumId.isNotBlank()) put("album_id", v.albumId)
                                                                    if (v.ytAlbumId.isNotBlank()) put("yt_album_id", v.ytAlbumId)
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
                                    submitLabel = if (reapplyIssue != null) "↻ Reapply Movie Request" else "Submit Movie Request",
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            if (showTmdbWebView) {
                                TmdbArtworkGalleryPane(
                                    tmdbId = confirmedTmdbDetail?.tmdbId ?: prefillDbMovie?.tmdbId,
                                    movieTitle = movieName,
                                    movieYear = yr,
                                    initialDetail = confirmedTmdbDetail,
                                    onBack = { showTmdbWebView = false },
                                    modifier = Modifier.fillMaxSize(),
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

@Composable
private fun TmdbArtworkGalleryPane(
    tmdbId: Int?,
    movieTitle: String,
    movieYear: Int?,
    initialDetail: TmdbMovieDetail?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(0) } // 0 = Posters (2:3), 1 = Backdrops (16:9)
    var detail by remember(tmdbId, initialDetail) { mutableStateOf(initialDetail) }
    var loading by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var copiedUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(tmdbId, movieTitle) {
        loading = true
        errMsg = null
        try {
            val resolvedId = tmdbId ?: detail?.tmdbId ?: run {
                val hits = SoundtrackApi.searchTmdbMovies(movieTitle.trim())
                hits.firstOrNull { movieYear == null || it.year == movieYear }?.tmdbId ?: hits.firstOrNull()?.tmdbId
            }
            if (resolvedId != null && resolvedId > 0) {
                detail = SoundtrackApi.getTmdbMovieDetail(resolvedId, forceRefresh = true)
            } else {
                errMsg = "No TMDB movie found for \"$movieTitle\""
            }
        } catch (e: Exception) {
            errMsg = e.message ?: "Failed to load TMDB images"
        } finally {
            loading = false
        }
    }

    val posters = detail?.posters.orEmpty()
    val backdrops = detail?.backdrops.orEmpty()
    val currentImages = if (activeTab == 0) posters else backdrops

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xF5141524))
            .border(1.dp, AppColors.Border, RoundedCornerShape(20.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassButton(text = "← Back to Preview", onClick = onBack)
                SelectableChip("Posters (2:3) · ${posters.size}", activeTab == 0) { activeTab = 0 }
                SelectableChip("Backdrops (16:9) · ${backdrops.size}", activeTab == 1) { activeTab = 1 }
                GlassButton(
                    text = if (loading) "Refreshing..." else "↻ Refresh",
                    onClick = {
                        if (loading) return@GlassButton
                        scope.launch {
                            loading = true
                            errMsg = null
                            try {
                                val resolvedId = detail?.tmdbId ?: tmdbId ?: run {
                                    val hits = SoundtrackApi.searchTmdbMovies(movieTitle.trim())
                                    hits.firstOrNull { movieYear == null || it.year == movieYear }?.tmdbId ?: hits.firstOrNull()?.tmdbId
                                }
                                if (resolvedId != null && resolvedId > 0) {
                                    detail = SoundtrackApi.getTmdbMovieDetail(resolvedId, forceRefresh = true)
                                }
                            } catch (e: Exception) {
                                errMsg = e.message ?: "Refresh failed"
                            } finally {
                                loading = false
                            }
                        }
                    },
                )
            }
            if (copiedUrl != null) {
                Text("✓ Copied! Go back & click Paste", color = Color(0xFF4ADE80), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (loading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = AppColors.Accent2, modifier = Modifier.size(34.dp))
                    Text("Loading TMDB posters & backdrops...", color = AppColors.Muted, fontSize = 13.sp)
                }
            }
        } else if (errMsg != null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("⚠ $errMsg", color = AppColors.DangerText, fontSize = 13.5.sp)
            }
        } else if (currentImages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No ${if (activeTab == 0) "posters" else "backdrops"} found on TMDB.", color = AppColors.Muted, fontSize = 14.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (activeTab == 0) 5 else 3),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                gridItems(currentImages, key = { it }) { imgUrl ->
                    val isCopied = copiedUrl == imgUrl
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x991C1E33))
                            .border(
                                1.5.dp,
                                if (isCopied) Color(0xFF4ADE80) else AppColors.BorderSoft,
                                RoundedCornerShape(14.dp),
                            )
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(if (activeTab == 0) 2f / 3f else 16f / 9f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(AppColors.Card),
                        ) {
                            AsyncImage(
                                model = tmdb(imgUrl, if (activeTab == 0) "w500" else "w780"),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Button(
                            onClick = {
                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(imgUrl))
                                copiedUrl = imgUrl
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isCopied) Color(0xFF22C55E) else AppColors.Accent2,
                            ),
                            contentPadding = PaddingValues(vertical = 6.dp),
                            modifier = Modifier.fillMaxWidth().height(34.dp),
                        ) {
                            Text(
                                text = if (isCopied) "✓ Copied" else "Copy",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}
