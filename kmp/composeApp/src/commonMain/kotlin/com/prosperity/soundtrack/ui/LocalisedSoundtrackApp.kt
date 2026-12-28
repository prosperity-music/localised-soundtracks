package com.prosperity.soundtrack.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.prosperity.soundtrack.copyTextToClipboard
import com.prosperity.soundtrack.data.SoundtrackApi
import com.prosperity.soundtrack.model.*
import com.prosperity.soundtrack.urlEncode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LocalisedSoundtrackApp(
    isMaximized: Boolean = false,
    onMinimize: () -> Unit = {},
    onToggleMaximize: () -> Unit = {},
    onCloseApp: () -> Unit = {},
    dragWrapper: @Composable (@Composable () -> Unit) -> Unit = { it() },
) {
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    var movies by remember { mutableStateOf<List<MovieEntry>>(emptyList()) }
    var loadingDb by remember { mutableStateOf(true) }
    var activeLang by remember { mutableStateOf("all") }
    var onlySongTv by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortBy by remember { mutableStateOf(SortOption.YEAR) }

    var pendingIssues by remember { mutableStateOf<List<PendingIssue>>(emptyList()) }
    var pendingLoading by remember { mutableStateOf(false) }

    var ghToken by remember { mutableStateOf("") }
    var ghUser by remember { mutableStateOf("") }

    var activeModalMovie by remember { mutableStateOf<MovieEntry?>(null) }
    var modalLang by remember { mutableStateOf<String?>(null) }
    var activeSong by remember { mutableStateOf<SongEntry?>(null) }
    var songLang by remember { mutableStateOf<String?>(null) }

    var comments by remember { mutableStateOf<List<IssueComment>>(emptyList()) }
    var commentsLoading by remember { mutableStateOf(false) }

    var showPendingDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var isAddMode by remember { mutableStateOf(false) }
    var addWizardStep by remember { mutableStateOf(AddWizardStep.SEARCH) }
    var addSearchQuery by remember { mutableStateOf("") }
    var addYearFilter by remember { mutableStateOf("") }
    var addSelectedAlbums by remember { mutableStateOf<List<SelectedAlbumEntry>>(emptyList()) }
    var confirmedTmdbItem by remember { mutableStateOf<TmdbMovieItem?>(null) }
    var confirmedTmdbDetail by remember { mutableStateOf<TmdbMovieDetail?>(null) }
    var prefillDbMovie by remember { mutableStateOf<MovieEntry?>(null) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var infoMd by remember { mutableStateOf("") }
    var showContributionsDialog by remember { mutableStateOf(false) }
    var userContributions by remember { mutableStateOf<List<UserContribution>>(emptyList()) }
    var contributionsLoading by remember { mutableStateOf(false) }
    var reapplyIssue by remember { mutableStateOf<UserContribution?>(null) }

    var lightboxUrl by remember { mutableStateOf<String?>(null) }
    var lightboxOrig by remember { mutableStateOf<String?>(null) }
    var lightboxCap by remember { mutableStateOf("") }

    var toastMsg by remember { mutableStateOf<String?>(null) }
    var logoutPrompt by remember { mutableStateOf(false) }

    // FLIP launch / delaunch animation state
    // Non-state map: only read on movie close animation, avoids recomposition/state writes during grid scroll
    val cardBoundsMap = remember { HashMap<String, Rect>() }
    var movieHeroRect by remember { mutableStateOf<Rect?>(null) }
    var songHeroRect by remember { mutableStateOf<Rect?>(null) }
    var songSourceRect by remember { mutableStateOf<Rect?>(null) }
    var songSourceUrl by remember { mutableStateOf("") }
    var flipJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    var flyUrl by remember { mutableStateOf<String?>(null) }
    var flyFromRect by remember { mutableStateOf<Rect?>(null) }
    var flyToRect by remember { mutableStateOf<Rect?>(null) }
    val flyProgress = remember { Animatable(0f) }
    var hideMovieHero by remember { mutableStateOf(false) }
    var isMovieFlying by remember { mutableStateOf(false) }
    var hideSongHero by remember { mutableStateOf(false) }
    var hideGridSlug by remember { mutableStateOf<String?>(null) }
    val appDensity = LocalDensity.current
    var rootWidthPx by remember { mutableStateOf(0f) }
    var rootHeightPx by remember { mutableStateOf(0f) }

    fun resetFlipState() {
        hideMovieHero = false
        isMovieFlying = false
        hideSongHero = false
        hideGridSlug = null
        flyUrl = null
        flyFromRect = null
        flyToRect = null
    }

    fun showToast(msg: String) {
        logoutPrompt = false
        toastMsg = msg
    }

    LaunchedEffect(toastMsg, logoutPrompt) {
        if (toastMsg != null || logoutPrompt) {
            delay(if (logoutPrompt) 5000 else 3500)
            toastMsg = null
            logoutPrompt = false
        }
    }

    fun copyToClipboard(text: String) {
        copyTextToClipboard(text)
    }

    fun findPollIssue(movieSlug: String, songSlug: String, lang: String?): PendingIssue? {
        return pendingIssues.find { it ->
            val p = it.patch
            if (p.movieSlug != movieSlug) return@find false
            if (songSlug.isNotBlank()) p.mode == "song" && p.songSlug == songSlug && (lang.isNullOrBlank() || p.lang == lang)
            else p.mode == "movie" && (lang.isNullOrBlank() || p.lang == lang)
        }
    }

    fun refreshComments(movieSlug: String, lang: String?) {
        val it = findPollIssue(movieSlug, "", lang)
        if (it == null) {
            comments = emptyList()
            commentsLoading = false
            return
        }
        scope.launch {
            commentsLoading = true
            comments = SoundtrackApi.loadMovieComments(ghToken, ghUser, it.number)
            commentsLoading = false
        }
    }

    fun launchMovieWithFlip(m: MovieEntry, fromRect: Rect?, coverUrl: String, coverLang: String? = null) {
        activeModalMovie = m
        val defaultLang = when {
            !coverLang.isNullOrBlank() && coverLang in m.languages -> coverLang
            activeLang != "all" && activeLang != "__new__" && activeLang in m.languages -> activeLang
            else -> m.languages.firstOrNull()
        }
        modalLang = defaultLang
        refreshComments(m.movieSlug, defaultLang)

        if (fromRect != null && coverUrl.isNotBlank()) {
            flipJob?.cancel()
            resetFlipState()
            val rw = rootWidthPx
            val rh = rootHeightPx
            val estTarget = with(appDensity) {
                val compact = rw > 0f && rw < 680.dp.toPx()
                val wPx = (if (compact) 210.dp else 330.dp).toPx()
                val hPx = wPx * 1.5f
                val widePos = (defaultLang?.let { m.artwork?.tvWideByLang?.get(it)?.position }
                    ?: m.artwork?.tvPosition).orEmpty()
                val leftPx = when {
                    compact -> ((rw - wPx) / 2f).coerceAtLeast(18.dp.toPx())
                    widePos == "left" && rw > 0f -> (rw - 40.dp.toPx() - wPx).coerceAtLeast(40.dp.toPx())
                    else -> 40.dp.toPx()
                }
                val topPx = if (compact) 68.dp.toPx() else ((rh - hPx) / 2f).coerceAtLeast(64.dp.toPx())
                Rect(leftPx, topPx, leftPx + wPx, topPx + hPx)
            }
            movieHeroRect = null
            hideMovieHero = true
            isMovieFlying = true
            hideGridSlug = m.movieSlug
            flyUrl = coverUrl
            flyFromRect = fromRect
            flyToRect = estTarget
            flipJob = scope.launch {
                try {
                    flyProgress.snapTo(0f)
                    flyProgress.animateTo(1f, tween(320, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
                    // Reveal poster & crossfade shimmer -> real content once poster lands
                    hideMovieHero = false
                    isMovieFlying = false
                    hideGridSlug = null
                    withFrameNanos {}
                } finally {
                    resetFlipState()
                }
            }
        } else {
            resetFlipState()
        }
    }

    fun closeMovieWithFlip() {
        val m = activeModalMovie ?: return
        val from = movieHeroRect
        val to = cardBoundsMap[m.movieSlug]
        val curLang = modalLang ?: m.languages.firstOrNull() ?: ""
        val rawPoster = (curLang.takeIf { it.isNotBlank() }?.let { m.artwork?.phoneCoversByLang?.get(it) })
            ?: m.artwork?.phoneCoverUrl ?: ""
        val url = tmdb(rawPoster, "w500")
        if (from != null && to != null && to.width > 0f && url.isNotBlank()) {
            flipJob?.cancel()
            resetFlipState()
            flipJob = scope.launch {
                try {
                    hideMovieHero = true
                    hideGridSlug = m.movieSlug
                    flyUrl = url
                    flyFromRect = from
                    flyToRect = to
                    flyProgress.snapTo(0f)
                    activeModalMovie = null
                    flyProgress.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
                    hideMovieHero = false
                    hideGridSlug = null
                    withFrameNanos {}
                } finally {
                    resetFlipState()
                }
            }
        } else {
            flipJob?.cancel()
            resetFlipState()
            activeModalMovie = null
        }
    }

    fun launchSongWithFlip(m: MovieEntry, idx: Int, fromRect: Rect?, coverUrl: String) {
        val s = m.songs.getOrNull(idx) ?: return
        activeSong = s
        songLang = if (modalLang != null && modalLang in s.versions) modalLang else s.versions.keys.firstOrNull()
        songSourceRect = fromRect
        songSourceUrl = coverUrl
        if (fromRect != null && coverUrl.isNotBlank()) {
            flipJob?.cancel()
            resetFlipState()
            flipJob = scope.launch {
                try {
                    songHeroRect = null
                    hideSongHero = true
                    flyUrl = coverUrl
                    flyFromRect = fromRect
                    flyToRect = fromRect
                    flyProgress.snapTo(0f)
                    repeat(16) {
                        withFrameNanos {}
                        if (songHeroRect != null) return@repeat
                    }
                    val target = songHeroRect
                    if (target != null && target.width > 0f && target.height > 0f) {
                        flyToRect = target
                        flyProgress.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
                    }
                    hideSongHero = false
                    withFrameNanos {}
                } finally {
                    resetFlipState()
                }
            }
        } else {
            resetFlipState()
        }
    }

    fun closeSongWithFlip() {
        val from = songHeroRect
        val to = songSourceRect
        val url = songSourceUrl
        if (from != null && to != null && to.width > 0f && url.isNotBlank()) {
            flipJob?.cancel()
            resetFlipState()
            flipJob = scope.launch {
                try {
                    hideSongHero = true
                    flyUrl = url
                    flyFromRect = from
                    flyToRect = to
                    flyProgress.snapTo(0f)
                    activeSong = null
                    flyProgress.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
                    hideSongHero = false
                    withFrameNanos {}
                } finally {
                    resetFlipState()
                }
            }
        } else {
            flipJob?.cancel()
            resetFlipState()
            activeSong = null
        }
    }

    fun refreshPending() {
        scope.launch {
            pendingLoading = true
            pendingIssues = SoundtrackApi.loadPendingIssues(ghToken, ghUser)
            pendingLoading = false
            activeModalMovie?.let { m -> refreshComments(m.movieSlug, modalLang) }
        }
    }

    fun startLogin() {
        if (com.prosperity.soundtrack.isWebPlatform) return
        showToast("Opening GitHub login in browser...")
        SoundtrackApi.startOAuthLogin { tok ->
            scope.launch {
                val user = SoundtrackApi.fetchGhUser(tok) ?: ""
                if (user.isNotBlank()) {
                    ghToken = tok
                    ghUser = user
                    SoundtrackApi.saveAuth(tok, user)
                    showToast("Logged in as @$user")
                    refreshPending()
                } else {
                    showToast("GitHub login failed.")
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!com.prosperity.soundtrack.isWebPlatform) {
            val (savedTok, savedUser) = SoundtrackApi.loadSavedAuth()
            if (savedTok.isNotBlank()) {
                val (verifiedUser, status) = SoundtrackApi.checkGhUser(savedTok)
                if (status == 401) {
                    ghToken = ""
                    ghUser = ""
                    SoundtrackApi.clearAuth()
                    showToast("GitHub session expired — please sign in again.")
                } else if (!verifiedUser.isNullOrBlank()) {
                    ghToken = savedTok
                    ghUser = verifiedUser
                    if (verifiedUser != savedUser) SoundtrackApi.saveAuth(ghToken, ghUser)
                } else {
                    // Keep saved login on temporary network/server errors instead of deleting auth.json
                    ghToken = savedTok
                    ghUser = savedUser
                }
            }
        }
        movies = SoundtrackApi.loadDb()
        loadingDb = false
        if (!com.prosperity.soundtrack.isWebPlatform) {
            refreshPending()
        }
    }

    LaunchedEffect(sortBy, activeLang, onlySongTv) {
        gridState.scrollToItem(0)
    }

    val statsText = remember(movies, loadingDb) {
        if (loadingDb) "Loading database..."
        else if (movies.isEmpty()) "Failed to load db.min.json"
        else {
            val totalSongs = movies.sumOf { it.songs.size }
            val totalVersions = movies.sumOf { m -> m.songs.sumOf { it.versions.size } }
            "${movies.size} movies · $totalSongs songs · $totalVersions versions"
        }
    }

    val langChips = remember(movies) {
        val counts = LinkedHashMap<String, Int>()
        counts["all"] = movies.size
        counts["__new__"] = movies.count { isNewMovie(it) }
        val langSet = mutableSetOf<String>()
        movies.forEach { m ->
            m.languages.forEach { l ->
                langSet.add(l)
                counts[l] = (counts[l] ?: 0) + 1
            }
        }
        listOf("all", "__new__").plus(langSet.sorted()).map { it to (counts[it] ?: 0) }
    }

    val filteredMovies = remember(movies, activeLang, onlySongTv, searchQuery, sortBy) {
        val q = searchQuery.trim().lowercase()
        movies.filter { m ->
            val langOk = when (activeLang) {
                "all" -> true
                "__new__" -> isNewMovie(m)
                else -> activeLang in m.languages
            }
            val tvOk = !onlySongTv || m.songs.any { it.tvWideUrl.isNotBlank() }
            val qOk = q.isBlank() ||
                m.movie.lowercase().contains(q) ||
                m.musicDirector.lowercase().contains(q) ||
                m.songs.any { s ->
                    s.canonicalTitle.lowercase().contains(q) ||
                        s.versions.values.any { v ->
                            v.title.lowercase().contains(q) ||
                                v.singers.lowercase().contains(q) ||
                                v.ytId.lowercase().contains(q) ||
                                v.id.lowercase().contains(q)
                        }
                }
            langOk && tvOk && qOk
        }.sortedWith { a, b ->
            when (sortBy) {
                SortOption.YEAR -> {
                    val aRecent = isRecentlyAdded(a)
                    val bRecent = isRecentlyAdded(b)
                    when {
                        aRecent != bRecent -> if (bRecent) 1 else -1
                        aRecent && bRecent -> (b.addedAt ?: 0L).compareTo(a.addedAt ?: 0L)
                        else -> {
                            val yCmp = b.year.compareTo(a.year)
                            if (yCmp != 0) yCmp else (b.addedAt ?: 0L).compareTo(a.addedAt ?: 0L)
                        }
                    }
                }
                SortOption.NAME -> a.movie.compareTo(b.movie, ignoreCase = true)
                SortOption.SONGS -> b.songs.size.compareTo(a.songs.size)
                SortOption.LANGS -> b.languages.size.compareTo(a.languages.size)
            }
        }
    }

    fun handleBackStep(): Boolean = when {
        lightboxUrl != null -> { lightboxUrl = null; true }
        showEditDialog -> { showEditDialog = false; true }
        isAddMode && addWizardStep != AddWizardStep.SEARCH -> {
            addWizardStep = AddWizardStep.SEARCH; true
        }
        isAddMode -> { isAddMode = false; true }
        showContributionsDialog -> { showContributionsDialog = false; true }
        showInfoDialog -> { showInfoDialog = false; true }
        showPendingDialog -> { showPendingDialog = false; true }
        activeSong != null -> { closeSongWithFlip(); true }
        activeModalMovie != null -> { closeMovieWithFlip(); true }
        else -> false
    }

    val overlayDepth = (if (activeModalMovie != null) 1 else 0) +
        (if (activeSong != null) 1 else 0) +
        (if (lightboxUrl != null) 1 else 0) +
        (if (showInfoDialog) 1 else 0) +
        (if (showPendingDialog) 1 else 0) +
        (if (showContributionsDialog) 1 else 0) +
        (if (showEditDialog) 1 else 0) +
        (if (isAddMode) 1 else 0)

    var prevOverlayDepth by remember { mutableStateOf(0) }
    LaunchedEffect(overlayDepth) {
        if (overlayDepth > prevOverlayDepth) {
            com.prosperity.soundtrack.pushWebHistoryOverlay()
        }
        prevOverlayDepth = overlayDepth
    }

    DisposableEffect(Unit) {
        val unregister = com.prosperity.soundtrack.registerWebBackHandler { handleBackStep() }
        onDispose { unregister() }
    }

    MeshBackground(
        modifier = Modifier
            .onPointerEvent(PointerEventType.Press) { ev ->
                if (ev.button == PointerButton.Back) {
                    handleBackStep()
                }
            }
            .onPreviewKeyEvent { ev ->
                if ((ev.key == Key.Escape || ev.key == Key.Back || ev.key == Key.NavigatePrevious) && ev.type == KeyEventType.KeyUp) {
                    handleBackStep()
                } else false
            }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isCompact = maxWidth < 680.dp
        with(appDensity) {
            rootWidthPx = maxWidth.toPx()
            rootHeightPx = maxHeight.toPx()
        }
        val gridCols = when {
            maxWidth < 460.dp -> 2
            maxWidth < 760.dp -> 3
            maxWidth < 1080.dp -> 4
            else -> 6
        }
        Column(modifier = Modifier.fillMaxSize()) {
            TopHeader(
                statsText = statsText,
                searchQuery = if (isAddMode) addSearchQuery else searchQuery,
                onSearchChange = { if (isAddMode) addSearchQuery = it else searchQuery = it },
                sortBy = sortBy,
                onSortChange = { sortBy = it },
                activeLang = activeLang,
                onLangChange = { activeLang = it },
                langChips = langChips,
                pendingCount = pendingIssues.size,
                onOpenPending = {
                    showPendingDialog = true
                    refreshPending()
                },
                isAddMode = isAddMode,
                yearFilter = addYearFilter,
                onYearFilterChange = { addYearFilter = it },
                isMaximized = isMaximized,
                isCompact = isCompact,
                onMinimize = onMinimize,
                onToggleMaximize = onToggleMaximize,
                onCloseApp = onCloseApp,
                dragWrapper = dragWrapper,
            )

            if (isAddMode && addWizardStep == AddWizardStep.SEARCH) {
                AddStep1SearchView(
                    query = addSearchQuery,
                    yearFilter = addYearFilter,
                    selectedAlbums = addSelectedAlbums,
                    existingMovies = movies,
                    confirmedTmdb = confirmedTmdbItem,
                    onConfirmTmdb = { tm ->
                        prefillDbMovie = null
                        confirmedTmdbItem = tm
                        confirmedTmdbDetail = null
                        if (tm != null) {
                            scope.launch {
                                confirmedTmdbDetail = runCatching { SoundtrackApi.getTmdbMovieDetail(tm.tmdbId) }.getOrNull()
                            }
                        }
                    },
                    onSelectExistingDbMovie = { m ->
                        val poster = m.artwork?.phoneCoverUrl?.takeIf { it.isNotBlank() }
                            ?: m.artwork?.phoneCoversByLang?.values?.firstOrNull().orEmpty()
                        prefillDbMovie = m
                        confirmedTmdbItem = TmdbMovieItem(
                            tmdbId = m.tmdbId ?: 0,
                            title = m.movie,
                            year = m.year.takeIf { it > 0 },
                            posterUrl = poster,
                        )
                        confirmedTmdbDetail = m.tmdbId?.let { tid ->
                            TmdbMovieDetail(
                                tmdbId = tid,
                                title = m.movie,
                                year = m.year.takeIf { it > 0 },
                                musicDirector = m.musicDirector,
                            )
                        }
                        addSearchQuery = m.movie
                        addSelectedAlbums = prefillSelectedAlbumsFromMovie(m)
                        addWizardStep = AddWizardStep.SEARCH
                    },
                    onQueryChange = { addSearchQuery = it },
                    onToggleAlbum = { item ->
                        if (addSelectedAlbums.any { it.id == item.id }) {
                            addSelectedAlbums = addSelectedAlbums.filterNot { it.id == item.id }
                        } else {
                            scope.launch {
                                try {
                                    val alb = if (item.source == "saavn") SoundtrackApi.getJioSaavnAlbum(item.id)
                                    else SoundtrackApi.getYtmAlbum(item.id)
                                    val lang = detectLanguageFromTitle(item.title, alb.language.ifBlank { item.language })
                                    addSelectedAlbums = addSelectedAlbums + SelectedAlbumEntry(
                                        id = item.id,
                                        source = item.source,
                                        title = alb.title.ifBlank { item.title },
                                        language = lang,
                                        year = alb.year ?: item.year,
                                        imageUrl = alb.imageUrl.ifBlank { item.image },
                                        album = alb,
                                    )
                                } catch (e: Exception) {
                                    showToast("Failed to load album: ${e.message ?: "error"}")
                                }
                            }
                        }
                    },
                    onToggleDirectAlbum = { entry ->
                        addSelectedAlbums = if (addSelectedAlbums.any { it.id == entry.id }) {
                            addSelectedAlbums.filterNot { it.id == entry.id }
                        } else {
                            addSelectedAlbums + entry
                        }
                    },
                    onRemoveSelected = { id -> addSelectedAlbums = addSelectedAlbums.filterNot { it.id == id } },
                    onNext = {
                        addSelectedAlbums = smartAssignAlbumLanguages(addSelectedAlbums)
                        addWizardStep = AddWizardStep.ARRANGE
                    },
                    onCancel = { isAddMode = false },
                )
            } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = if (isCompact) 16.dp else 96.dp,
                        end = if (isCompact) 16.dp else 96.dp,
                        bottom = if (isCompact) 0.dp else 16.dp,
                    ),
            ) {
                if (loadingDb) {
                    ShimmerMovieGrid(
                        columns = gridCols,
                        isCompact = isCompact,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (filteredMovies.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(AppColors.Card)
                                .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(24.dp))
                                .padding(horizontal = 28.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(AppColors.Accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SearchOff,
                                    contentDescription = null,
                                    tint = AppColors.Accent,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Text(
                                text = if (movies.isEmpty()) "Couldn't load soundtracks" else "No matching soundtracks",
                                color = AppColors.Text,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (movies.isEmpty()) "Check your connection and retry loading the database."
                                else "Try clearing your search query or switching back to All languages.",
                                color = AppColors.Muted,
                                fontSize = 13.sp,
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(AppColors.Accent)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable {
                                        if (movies.isEmpty()) {
                                            loadingDb = true
                                            scope.launch {
                                                movies = SoundtrackApi.loadDb()
                                                loadingDb = false
                                            }
                                        } else {
                                            searchQuery = ""
                                            activeLang = "all"
                                            onlySongTv = false
                                        }
                                    }
                                    .padding(horizontal = 18.dp, vertical = 9.dp),
                            ) {
                                Text(
                                    text = if (movies.isEmpty()) "Retry" else "Reset filters",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(gridCols),
                        horizontalArrangement = Arrangement.spacedBy(if (isCompact) 12.dp else 16.dp),
                        verticalArrangement = Arrangement.spacedBy(if (isCompact) 14.dp else 18.dp),
                        contentPadding = PaddingValues(top = 8.dp, bottom = if (isCompact) 92.dp else 36.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(filteredMovies, key = { it.movieSlug }) { m ->
                            MovieCard(
                                movie = m,
                                activeLang = activeLang,
                                hidePoster = hideGridSlug == m.movieSlug,
                                modifier = Modifier.animateItem(),
                                onBoundsChanged = { cardBoundsMap[m.movieSlug] = it },
                                onClick = { rect, coverUrl, coverLang ->
                                    launchMovieWithFlip(m, rect, coverUrl, coverLang)
                                },
                            )
                        }
                    }
                }
            }
            }
        }

        // Floating Sidebar Pill (Left on Desktop, Bottom on Phone)
        SidebarPill(
            isTvFilter = onlySongTv,
            isAddMode = isAddMode,
            isBottomBar = isCompact,
            ghToken = ghToken,
            ghUser = ghUser,
            pendingCount = pendingIssues.size,
            onHome = {
                isAddMode = false
                onlySongTv = false
                activeLang = "all"
                searchQuery = ""
                scope.launch { gridState.animateScrollToItem(0) }
            },
            onToggleTv = { isAddMode = false; onlySongTv = !onlySongTv },
            onAddMovie = {
                reapplyIssue = null
                prefillDbMovie = null
                confirmedTmdbItem = null
                confirmedTmdbDetail = null
                isAddMode = true
                addWizardStep = AddWizardStep.SEARCH
                addSearchQuery = ""
                addYearFilter = ""
                addSelectedAlbums = emptyList()
            },
            onOpenPending = {
                showPendingDialog = true
                refreshPending()
            },
            onAuthClick = {
                if (ghToken.isBlank()) startLogin()
                else showToast("Signed in as @$ghUser")
            },
            onOpenContributions = {
                showContributionsDialog = true
                contributionsLoading = true
                scope.launch {
                    userContributions = SoundtrackApi.loadUserContributions(ghToken, ghUser)
                    contributionsLoading = false
                }
            },
            onLogoutClick = {
                if (ghToken.isNotBlank()) {
                    toastMsg = null
                    logoutPrompt = true
                }
            },
            onInfoClick = {
                showInfoDialog = true
                if (infoMd.isBlank()) {
                    scope.launch { infoMd = SoundtrackApi.loadInfoMd() }
                }
            },
            modifier = if (isCompact) {
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp)
            } else {
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 14.dp)
            },
        )
        } // end BoxWithConstraints

        // Movie Detail Modal (instant entry so FLIP poster launches on frame 1 without pause)
        AnimatedVisibility(
            visible = activeModalMovie != null,
            enter = EnterTransition.None,
            exit = fadeOut(tween(180)),
        ) {
            activeModalMovie?.let { m ->
                val poll = findPollIssue(m.movieSlug, "", modalLang)
                MovieDetailDialog(
                    movie = m,
                    modalLang = modalLang,
                    pollIssue = poll,
                    comments = comments,
                    commentsLoading = commentsLoading,
                    hideHeroPoster = hideMovieHero,
                    showSkeleton = isMovieFlying,
                    onHeroPosterBounds = {
                        movieHeroRect = it
                        if (isMovieFlying && it.width > 0f && it.height > 0f) {
                            flyToRect = it
                        }
                    },
                    onSelectLang = { l ->
                        modalLang = l
                        refreshComments(m.movieSlug, l)
                    },
                    onClose = { closeMovieWithFlip() },
                    onFilterDirector = { dir ->
                        activeSong = null
                        activeModalMovie = null
                        searchQuery = dir
                    },
                    onVotePoll = { content ->
                        if (ghToken.isBlank()) {
                            startLogin()
                        } else {
                            scope.launch {
                                if (poll != null) {
                                    val updated = SoundtrackApi.voteOnIssue(ghToken, poll, content)
                                    pendingIssues = pendingIssues.map { if (it.number == updated.number) updated else it }
                                } else {
                                    val created = SoundtrackApi.createAndVotePoll(ghToken, ghUser, m, "", modalLang ?: "", content)
                                    if (created != null) pendingIssues = listOf(created) + pendingIssues
                                    else showToast("GitHub vote failed.")
                                }
                            }
                        }
                    },
                    onEdit = { showEditDialog = true },
                    onShare = {
                        val url = "https://soundtracks.prosperitymusic.site/#movie=${urlEncode(m.movieSlug)}&lang=${urlEncode(modalLang ?: "")}"
                        copyToClipboard(url)
                        showToast("Share link copied!")
                    },
                    onOpenLightbox = { url, orig, cap ->
                        lightboxUrl = url
                        lightboxOrig = orig
                        lightboxCap = cap
                    },
                    onOpenSong = { idx, rect, coverUrl ->
                        launchSongWithFlip(m, idx, rect, coverUrl)
                    },
                    onSubmitComment = { text ->
                        if (ghToken.isBlank()) {
                            startLogin()
                        } else {
                            scope.launch {
                                var target = findPollIssue(m.movieSlug, "", modalLang)
                                if (target == null) {
                                    target = SoundtrackApi.createAndVotePoll(ghToken, ghUser, m, "", modalLang ?: "", "+1")
                                    if (target != null) pendingIssues = listOf(target) + pendingIssues
                                }
                                if (target != null && SoundtrackApi.postIssueComment(ghToken, target.number, text)) {
                                    refreshComments(m.movieSlug, modalLang)
                                    showToast("Comment posted!")
                                } else {
                                    showToast("Failed to post comment.")
                                }
                            }
                        }
                    },
                    onReactComment = { c, content ->
                        if (ghToken.isBlank()) {
                            startLogin()
                        } else {
                            scope.launch {
                                val updated = SoundtrackApi.reactToComment(ghToken, c, content)
                                comments = comments.map { if (it.id == updated.id) updated else it }
                            }
                        }
                    },
                )
            }
        }

        // Song Detail Sheet (pure fade so FLIP heroRect is never distorted by parent scale)
        val curMovie = activeModalMovie
        val curSong = activeSong
        AnimatedVisibility(
            visible = curMovie != null && curSong != null,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
        ) {
            if (curMovie != null && curSong != null) {
                val sPoll = findPollIssue(curMovie.movieSlug, curSong.slug, songLang)
                SongDetailDialog(
                    movie = curMovie,
                    song = curSong,
                    songLang = songLang,
                    pollIssue = sPoll,
                    hideHeroPoster = hideSongHero,
                    onHeroPosterBounds = { songHeroRect = it },
                    onSelectLang = { songLang = it },
                    onVotePoll = { content ->
                        if (ghToken.isBlank()) {
                            startLogin()
                        } else {
                            scope.launch {
                                if (sPoll != null) {
                                    val updated = SoundtrackApi.voteOnIssue(ghToken, sPoll, content)
                                    pendingIssues = pendingIssues.map { if (it.number == updated.number) updated else it }
                                } else {
                                    val created = SoundtrackApi.createAndVotePoll(ghToken, ghUser, curMovie, curSong.slug, songLang ?: "", content)
                                    if (created != null) pendingIssues = listOf(created) + pendingIssues
                                    else showToast("GitHub vote failed.")
                                }
                            }
                        }
                    },
                    onShare = {
                        val url = "https://soundtracks.prosperitymusic.site/#movie=${urlEncode(curMovie.movieSlug)}&lang=${urlEncode(modalLang ?: "")}&song=${urlEncode(curSong.slug)}&slang=${urlEncode(songLang ?: "")}"
                        copyToClipboard(url)
                        showToast("Song link copied!")
                    },
                    onOpenLightbox = { url, orig, cap ->
                        lightboxUrl = url
                        lightboxOrig = orig
                        lightboxCap = cap
                    },
                    onClose = { closeSongWithFlip() },
                )
            }
        }

        // Community Polls Dialog
        AnimatedVisibility(
            visible = showPendingDialog,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.96f, animationSpec = tween(220)),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.97f, animationSpec = tween(150)),
        ) {
            PendingPollsDialog(
                issues = pendingIssues,
                movies = movies,
                loading = pendingLoading,
                onVote = { issue, content ->
                    if (ghToken.isBlank()) {
                        startLogin()
                    } else {
                        scope.launch {
                            val updated = SoundtrackApi.voteOnIssue(ghToken, issue, content)
                            pendingIssues = pendingIssues.map { if (it.number == updated.number) updated else it }
                        }
                    }
                },
                onOpenLightbox = { url, orig, cap ->
                    lightboxUrl = url
                    lightboxOrig = orig
                    lightboxCap = cap
                },
                onClose = { showPendingDialog = false },
            )
        }

        // Edit Artwork Dialog
        AnimatedVisibility(
            visible = showEditDialog && curMovie != null,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.96f, animationSpec = tween(220)),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.97f, animationSpec = tween(150)),
        ) {
            val editMovie = curMovie ?: return@AnimatedVisibility
            EditArtworkDialog(
                movie = editMovie,
                initialLang = modalLang,
                onClose = { showEditDialog = false },
                onPreviewLocal = { updated ->
                    movies = movies.map { if (it.movieSlug == updated.movieSlug) updated else it }
                    activeModalMovie = updated
                    showToast("Preview applied locally.")
                },
                onCopyJson = { jsonText ->
                    copyToClipboard(jsonText)
                    showToast("Updated movie JSON copied!")
                },
                onSubmitGithub = { title, body, updated ->
                    movies = movies.map { if (it.movieSlug == updated.movieSlug) updated else it }
                    activeModalMovie = updated
                    scope.launch {
                        if (ghToken.isNotBlank()) {
                            val num = SoundtrackApi.submitIssue(ghToken, title, body)
                            if (num != null) {
                                showEditDialog = false
                                showToast("Submitted! Issue #$num")
                                refreshPending()
                                return@launch
                            }
                        }
                        val fullUrl = "${SoundtrackApi.REPO_ISSUE_NEW}?labels=artwork-update&title=${urlEncode(title)}&body=${urlEncode(body)}"
                        if (fullUrl.length > 6500) {
                            copyToClipboard(body)
                            SoundtrackApi.openUrl("${SoundtrackApi.REPO_ISSUE_NEW}?labels=artwork-update&title=${urlEncode(title)}")
                            showToast("Body copied to clipboard — paste (Ctrl+V) in GitHub Issue!")
                        } else {
                            SoundtrackApi.openUrl(fullUrl)
                            showToast("Opened GitHub Issue in browser.")
                        }
                        showEditDialog = false
                    }
                },
            )
        }

        // Add Movie Automation Wizard (Steps 2, 3)
        if (isAddMode && addWizardStep != AddWizardStep.SEARCH) {
            AddMovieWizardOverlay(
                step = addWizardStep,
                selectedAlbums = addSelectedAlbums,
                reapplyIssue = reapplyIssue,
                existingMovies = movies,
                confirmedTmdbDetail = confirmedTmdbDetail,
                prefillDbMovie = prefillDbMovie,
                onUpdateAlbums = { addSelectedAlbums = it },
                onStepChange = { addWizardStep = it },
                onClose = {
                    isAddMode = false
                    reapplyIssue = null
                },
                onSubmitIssue = { title, body ->
                    scope.launch {
                        val targetReapply = reapplyIssue
                        if (targetReapply != null && ghToken.isNotBlank()) {
                            val ok = SoundtrackApi.updateIssue(ghToken, targetReapply.number, title, body)
                            if (ok) {
                                isAddMode = false
                                reapplyIssue = null
                                showToast("Reapplied! Issue #${targetReapply.number} updated for GitHub Beat Check.")
                                return@launch
                            }
                        }
                        if (ghToken.isNotBlank()) {
                            val num = SoundtrackApi.submitIssue(ghToken, title, body)
                            if (num != null) {
                                isAddMode = false
                                reapplyIssue = null
                                showToast("Submitted! Issue #$num")
                                return@launch
                            }
                        }
                        val fullUrl = "${SoundtrackApi.REPO_ISSUE_NEW}?title=${urlEncode(title)}&body=${urlEncode(body)}"
                        if (fullUrl.length > 6500) {
                            copyToClipboard(body)
                            SoundtrackApi.openUrl("${SoundtrackApi.REPO_ISSUE_NEW}?title=${urlEncode(title)}")
                            showToast("Movie JSON copied to clipboard — paste (Ctrl+V) in GitHub Issue!")
                        } else {
                            SoundtrackApi.openUrl(fullUrl)
                            showToast("Opened GitHub Issue in browser.")
                        }
                        isAddMode = false
                        reapplyIssue = null
                    }
                },
            )
        }

        // About & Info Dialog
        AnimatedVisibility(
            visible = showInfoDialog,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.96f, animationSpec = tween(220)),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.97f, animationSpec = tween(150)),
        ) {
            InfoDialog(
                markdown = infoMd,
                onClose = { showInfoDialog = false },
            )
        }

        // My Contributions & Live Status Dialog
        AnimatedVisibility(
            visible = showContributionsDialog,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.96f, animationSpec = tween(220)),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.97f, animationSpec = tween(150)),
        ) {
            UserContributionsDialog(
                ghUser = ghUser,
                items = userContributions,
                loading = contributionsLoading,
                onRefresh = {
                    contributionsLoading = true
                    scope.launch {
                        userContributions = SoundtrackApi.loadUserContributions(ghToken, ghUser)
                        contributionsLoading = false
                    }
                },
                onOpenIssue = { url -> SoundtrackApi.openUrl(url) },
                onReapply = { item ->
                    showContributionsDialog = false
                    reapplyIssue = item
                    isAddMode = true
                    addWizardStep = AddWizardStep.ARRANGE
                },
                onClose = { showContributionsDialog = false },
            )
        }

        // Lightbox Overlay
        LightboxOverlay(
            imageUrl = lightboxUrl,
            originalUrl = lightboxOrig,
            caption = lightboxCap,
            onClose = { lightboxUrl = null },
        )

        // Toast Banner
        ToastBanner(
            message = toastMsg,
            isLogoutPrompt = logoutPrompt,
            ghUser = ghUser,
            onConfirmLogout = {
                logoutPrompt = false
                ghToken = ""
                ghUser = ""
                SoundtrackApi.clearAuth()
                showToast("Logged out")
            },
            onCancelLogout = { logoutPrompt = false },
        )

        // FLIP Fly Poster Overlay (fixed source size = instant Coil cache hit, GPU graphicsLayer scales to target with 0 re-layout)
        val curFlyUrl = flyUrl
        val fFrom = flyFromRect
        val fTo = flyToRect
        if (curFlyUrl != null && fFrom != null && fTo != null && fFrom.width > 0f && fFrom.height > 0f && fTo.width > 0f && fTo.height > 0f) {
            val t = flyProgress.value
            val sizeT = if (fTo.width > fFrom.width) (t / 0.62f).coerceIn(0f, 1f) else t
            val density = LocalDensity.current
            val curLeft = fFrom.left + (fTo.left - fFrom.left) * t
            val curTop = fFrom.top + (fTo.top - fFrom.top) * t
            val curW = fFrom.width + (fTo.width - fFrom.width) * sizeT
            val curH = fFrom.height + (fTo.height - fFrom.height) * sizeT
            val baseW = fFrom.width
            val baseH = fFrom.height
            AsyncImage(
                model = curFlyUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(
                        width = with(density) { baseW.toDp() },
                        height = with(density) { baseH.toDp() },
                    )
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0f)
                        translationX = curLeft
                        translationY = curTop
                        scaleX = curW / baseW
                        scaleY = curH / baseH
                    }
                    .clip(RoundedCornerShape(16.dp)),
            )
        }
    }
}
