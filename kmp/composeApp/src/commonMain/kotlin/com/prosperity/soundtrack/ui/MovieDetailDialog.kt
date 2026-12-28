package com.prosperity.soundtrack.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.prosperity.soundtrack.model.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MovieDetailDialog(
    movie: MovieEntry,
    modalLang: String?,
    pollIssue: PendingIssue?,
    comments: List<IssueComment>,
    commentsLoading: Boolean,
    hideHeroPoster: Boolean = false,
    showSkeleton: Boolean = false,
    onHeroPosterBounds: (Rect) -> Unit = {},
    onSelectLang: (String) -> Unit,
    onClose: () -> Unit,
    onFilterDirector: (String) -> Unit,
    onVotePoll: (String) -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onOpenLightbox: (String, String, String) -> Unit,
    onOpenSong: (Int, Rect?, String) -> Unit,
    onSubmitComment: (String) -> Unit,
    onReactComment: (IssueComment, String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val curLang = modalLang ?: movie.languages.firstOrNull() ?: ""
    val langPhone = curLang.takeIf { it.isNotBlank() }?.let { movie.artwork?.phoneCoversByLang?.get(it) }
    val rawPoster = langPhone ?: movie.artwork?.phoneCoverUrl ?: ""
    val posterUrl = tmdb(rawPoster, "w500")
    val posterLabel = if (!langPhone.isNullOrBlank()) "$curLang Cover" else "Default Cover"

    val langWideObj = curLang.takeIf { it.isNotBlank() }?.let { movie.artwork?.tvWideByLang?.get(it) }
    val rawWide = langWideObj?.url?.ifBlank { null } ?: movie.artwork?.tvWideUrl ?: ""
    val wideUrl = tmdb(rawWide, "w1280")
    val widePos = langWideObj?.position?.ifBlank { null } ?: movie.artwork?.tvPosition ?: "center"

    val wideAlign = when (widePos) {
        "left" -> Alignment.CenterStart
        "right" -> Alignment.CenterEnd
        else -> Alignment.Center
    }
    val hasDarkBackdrop = wideUrl.isNotBlank()
    val heroText = if (hasDarkBackdrop) Color(0xFFF8F9FC) else AppColors.Text
    val heroMuted = if (hasDarkBackdrop) Color(0xFFC4C9DE) else AppColors.Muted

    var langMenuOpen by remember { mutableStateOf(false) }
    var commentText by remember { mutableStateOf("") }
    val songRowScroll = rememberScrollState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.ModalBg),
    ) {
        // Fixed Full-Bleed TV Wide Backdrop with smooth Crossfade (deferred until poster lands so FLIP animation never stutters)
        Crossfade(
            targetState = if (showSkeleton) "" else wideUrl,
            animationSpec = tween(280),
            modifier = Modifier.fillMaxSize(),
        ) { targetWide ->
            if (targetWide.isNotBlank()) {
                AsyncImage(
                    model = targetWide,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = wideAlign,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (wideUrl.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0x330B0C14), Color(0x7A0B0C14), Color(0xF00B0C14)),
                        )
                    )
                    .background(
                        if (widePos == "left") {
                            Brush.horizontalGradient(listOf(Color(0x2E0B0C14), Color(0x880B0C14), Color(0xE00B0C14)))
                        } else {
                            Brush.horizontalGradient(listOf(Color(0xE00B0C14), Color(0x880B0C14), Color(0x2E0B0C14)))
                        }
                    ),
            )
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isCompact = maxWidth < 680.dp
            val heroMinHeight = (maxHeight - 86.dp).coerceAtLeast(if (isCompact) 420.dp else 560.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isCompact) 18.dp else 40.dp, vertical = if (isCompact) 16.dp else 22.dp),
            ) {
                // Top Back Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassButton(text = "Back", icon = Icons.Rounded.ChevronLeft, onClick = onClose)
                }
                if (isCompact) Spacer(Modifier.height(14.dp))

            val isLeftFocus = widePos == "left" && !isCompact

            @Composable
            fun PosterColumn() {
                val pInteraction = remember { MutableInteractionSource() }
                val pHovered by pInteraction.collectIsHoveredAsState()
                val pScale by animateFloatAsState(
                    targetValue = if (pHovered) 1.02f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                )
                val pBorder by animateColorAsState(
                    targetValue = if (pHovered) AppColors.Accent.copy(alpha = 0.72f) else AppColors.Border,
                    animationSpec = tween(180),
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(if (isCompact) 210.dp else 330.dp)
                            .aspectRatio(2f / 3f)
                            .onGloballyPositioned { onHeroPosterBounds(it.boundsInRoot()) }
                            .graphicsLayer {
                                scaleX = pScale
                                scaleY = pScale
                                alpha = if (hideHeroPoster) 0f else 1f
                            }
                            .clip(RoundedCornerShape(18.dp))
                            .background(AppColors.Card)
                            .border(1.dp, pBorder, RoundedCornerShape(18.dp))
                            .hoverable(pInteraction)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(enabled = posterUrl.isNotBlank()) {
                                onOpenLightbox(rawPoster, rawPoster, "${movie.movie} — $posterLabel")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Crossfade(
                            targetState = posterUrl,
                            animationSpec = tween(260),
                            modifier = Modifier.fillMaxSize(),
                        ) { targetPoster ->
                            if (targetPoster.isNotBlank()) {
                                AsyncImage(
                                    model = targetPoster,
                                    contentDescription = movie.movie,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(movie.movie, color = AppColors.Muted, fontSize = 14.sp)
                                }
                            }
                        }
                    }

                    if (!isCompact && movie.languages.isNotEmpty()) {
                        PosterLangDropdown(
                            languages = movie.languages,
                            currentLang = curLang,
                            alignEnd = isLeftFocus,
                            openUpward = true,
                            onSelectLang = onSelectLang,
                        )
                    }
                }
            }

            @Composable
            fun InfoColumn(infoMod: Modifier = Modifier) {
                Crossfade(
                    targetState = showSkeleton,
                    animationSpec = tween(220),
                    modifier = infoMod,
                ) { loadingSkeleton ->
                    if (loadingSkeleton) {
                        val shTrans = rememberInfiniteTransition()
                        val shShift by shTrans.animateFloat(
                            initialValue = -260f,
                            targetValue = 760f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 1100, easing = LinearEasing),
                                repeatMode = RepeatMode.Restart,
                            ),
                        )
                        val shBase = if (AppColors.isDarkTheme || hasDarkBackdrop) Color(0xFF1D2033) else Color(0xFFE2E6F0)
                        val shHi = if (AppColors.isDarkTheme || hasDarkBackdrop) Color(0xFF2E324D) else Color(0xFFF1F4FA)
                        val shBrush = Brush.linearGradient(
                            colors = listOf(shBase, shHi, shBase),
                            start = Offset(shShift, shShift * 0.3f),
                            end = Offset(shShift + 260f, shShift * 0.3f + 260f),
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = if (isCompact) Alignment.CenterHorizontally else if (isLeftFocus) Alignment.End else Alignment.Start,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            // Title + subtitle skeleton
                            Box(
                                modifier = Modifier
                                    .width(if (isCompact) 210.dp else 300.dp)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(shBrush),
                            )
                            // Metadata pills skeleton
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.width(56.dp).height(28.dp).clip(RoundedCornerShape(999.dp)).background(shBrush))
                                Box(Modifier.width(124.dp).height(28.dp).clip(RoundedCornerShape(999.dp)).background(shBrush))
                                Box(Modifier.width(140.dp).height(28.dp).clip(RoundedCornerShape(999.dp)).background(shBrush))
                            }
                            // Action pills skeleton
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.width(78.dp).height(36.dp).clip(RoundedCornerShape(999.dp)).background(shBrush))
                                Box(Modifier.width(88.dp).height(36.dp).clip(RoundedCornerShape(999.dp)).background(shBrush))
                                Box(Modifier.width(136.dp).height(36.dp).clip(RoundedCornerShape(999.dp)).background(shBrush))
                            }
                            Spacer(Modifier.height(if (isCompact) 14.dp else 36.dp))
                            Box(Modifier.width(110.dp).height(18.dp).clip(RoundedCornerShape(6.dp)).background(shBrush))
                            // Song cards skeleton (2 rows of 3 on phone, 5 cards on desktop)
                            if (isCompact) {
                                repeat(2) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        repeat(3) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .aspectRatio(2f / 3f)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(shBrush),
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(0.72f)
                                                        .height(12.dp)
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(shBrush),
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    repeat(5) {
                                        Column(
                                            modifier = Modifier.width(152.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(2f / 3f)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(shBrush),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.72f)
                                                    .height(12.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(shBrush),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (isLeftFocus) Alignment.End else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                        Text(
                            text = movie.movie,
                            color = heroText,
                            fontSize = 34.sp,
                            lineHeight = 40.sp,
                            fontWeight = FontWeight.Bold,
                        )

                        // Metadata + Action Pills (Year, Songs, Director, Version, Like, Share)
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, if (isCompact) Alignment.CenterHorizontally else if (isLeftFocus) Alignment.End else Alignment.Start),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (isCompact && movie.languages.isNotEmpty()) {
                                PosterLangDropdown(
                                    languages = movie.languages,
                                    currentLang = curLang,
                                    alignEnd = false,
                                    openUpward = false,
                                    onSelectLang = onSelectLang,
                                )
                            }
                            if (movie.year > 0) {
                                Text(
                                    text = "${movie.year}",
                                    color = AppColors.Text,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(AppColors.Card2)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                            Text(
                                text = "${movie.songs.size} songs · ${movie.languages.size} langs",
                                color = AppColors.Muted,
                                fontSize = 12.5.sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(AppColors.Card)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                            if (movie.musicDirector.isNotBlank()) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(AppColors.Card)
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable { onFilterDirector(movie.musicDirector) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(Icons.Rounded.Album, contentDescription = null, tint = AppColors.Accent, modifier = Modifier.size(13.dp))
                                    Text(
                                        text = movie.musicDirector,
                                        color = AppColors.Text,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }

                        // Poll Like + Edit + Share Row
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, if (isCompact) Alignment.CenterHorizontally else if (isLeftFocus) Alignment.End else Alignment.Start),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        ) {
                            if (!com.prosperity.soundtrack.isWebPlatform) {
                                val liked = pollIssue?.myVote == "+1"
                                val upCount = pollIssue?.uniqueUp ?: 0
                                val likeInt = remember { MutableInteractionSource() }
                                val likeHov by likeInt.collectIsHoveredAsState()
                                val likeScale by animateFloatAsState(
                                    targetValue = if (likeHov) 1.05f else 1f,
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                )
                                val likeBg by animateColorAsState(
                                    targetValue = if (liked) AppColors.Accent.copy(alpha = 0.22f) else AppColors.Card2,
                                    animationSpec = tween(180),
                                )
                                val likeBorder by animateColorAsState(
                                    targetValue = if (liked) AppColors.Accent else AppColors.Border,
                                    animationSpec = tween(180),
                                )
                                Row(
                                    modifier = Modifier
                                        .height(36.dp)
                                        .graphicsLayer { scaleX = likeScale; scaleY = likeScale }
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(likeBg)
                                        .border(1.dp, likeBorder, RoundedCornerShape(999.dp))
                                        .hoverable(likeInt)
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable { onVotePoll("+1") }
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Favorite,
                                        contentDescription = "Like",
                                        tint = if (liked) AppColors.Accent else AppColors.Muted,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = upCount.toString(),
                                        color = AppColors.Text,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                    )
                                }

                                if (pollIssue?.labels?.contains("needs-reupdate") == true) {
                                    Row(
                                        modifier = Modifier
                                            .height(36.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color(0x2EEAB308))
                                            .border(1.dp, Color(0x66EAB308), RoundedCornerShape(999.dp))
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFACC15)))
                                        Text(
                                            "Needs Re-update",
                                            color = AppColors.Text,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }

                                GlassButton(
                                    text = "Edit",
                                    icon = Icons.Outlined.Edit,
                                    onClick = onEdit,
                                )
                            }
                            GlassButton(
                                text = "Share",
                                icon = Icons.Outlined.Share,
                                onClick = onShare,
                            )
                            val contributorRaw = movie.contributedBy.ifBlank { pollIssue?.userLogin ?: "" }
                            val contributors = contributorRaw.split(",").map { it.trim().removePrefix("@") }.filter { it.isNotBlank() }.distinct()
                            if (contributors.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(AppColors.Card2)
                                        .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(999.dp))
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy((-5).dp)) {
                                        contributors.take(3).forEach { uname ->
                                            AsyncImage(
                                                model = "https://github.com/$uname.png?size=48",
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(18.dp).clip(CircleShape).border(1.dp, AppColors.SurfaceDark, CircleShape),
                                            )
                                        }
                                    }
                                    Text(
                                        "By ${contributors.joinToString(", ") { "@$it" }}",
                                        color = AppColors.Muted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }

                        // Songs (3-column grid on Phone, horizontal carousel on Desktop)
                        if (movie.songs.isNotEmpty()) {
                            Spacer(Modifier.height(if (isCompact) 18.dp else 44.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    "Songs (${movie.songs.size})",
                                    color = heroText,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (!isCompact) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        GlassIconButton(Icons.Rounded.ChevronLeft, "Previous") {
                                            scope.launch { songRowScroll.animateScrollTo((songRowScroll.value - 260).coerceAtLeast(0)) }
                                        }
                                        GlassIconButton(Icons.Rounded.ChevronRight, "Next") {
                                            scope.launch { songRowScroll.animateScrollTo(songRowScroll.value + 260) }
                                        }
                                    }
                                }
                            }

                            @Composable
                            fun SongThumbCard(idx: Int, s: SongEntry, cardMod: Modifier) {
                                val v = s.versions[curLang] ?: s.versions.values.firstOrNull() ?: return
                                val cover = tmdb(
                                    v.coverUrl.ifBlank { null }
                                        ?: movie.artwork?.phoneCoversByLang?.get(curLang)
                                        ?: movie.artwork?.phoneCoverUrl,
                                    "w342",
                                )
                                val title = v.title.ifBlank { s.canonicalTitle }
                                val sInteraction = remember { MutableInteractionSource() }
                                val sHovered by sInteraction.collectIsHoveredAsState()
                                val sScale by animateFloatAsState(
                                    targetValue = if (sHovered) 1.035f else 1f,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                )
                                val sLift by animateFloatAsState(
                                    targetValue = if (sHovered) -5f else 0f,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                )
                                val sBorder by animateColorAsState(
                                    targetValue = if (sHovered) AppColors.Accent.copy(alpha = 0.72f) else AppColors.BorderSoft,
                                    animationSpec = tween(160),
                                )
                                var sRect by remember { mutableStateOf<Rect?>(null) }
                                Column(
                                    modifier = cardMod
                                        .graphicsLayer {
                                            scaleX = sScale
                                            scaleY = sScale
                                            translationY = sLift
                                        }
                                        .hoverable(sInteraction)
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable { onOpenSong(idx, sRect, cover) },
                                    horizontalAlignment = Alignment.Start,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(2f / 3f)
                                            .onGloballyPositioned { sRect = it.boundsInRoot() }
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(AppColors.Card2)
                                            .border(1.dp, sBorder, RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (cover.isNotBlank()) {
                                            AsyncImage(
                                                model = cover,
                                                contentDescription = title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Icon(Icons.Rounded.MusicNote, null, tint = AppColors.Muted)
                                        }
                                    }
                                    Text(
                                        text = title,
                                        color = heroText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            if (isCompact) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    movie.songs.withIndex().toList().chunked(3).forEach { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            rowItems.forEach { (idx, s) ->
                                                SongThumbCard(idx, s, Modifier.weight(1f))
                                            }
                                            repeat(3 - rowItems.size) {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                        .drawWithContent {
                                            drawContent()
                                            val leftFade = if (songRowScroll.value > 8) 0.05f else 0f
                                            val rightFade = if (songRowScroll.value < songRowScroll.maxValue - 8) 0.90f else 1f
                                            drawRect(
                                                brush = Brush.horizontalGradient(
                                                    0f to if (leftFade > 0f) Color.Transparent else Color.Black,
                                                    leftFade to Color.Black,
                                                    rightFade to Color.Black,
                                                    1f to if (rightFade < 1f) Color.Transparent else Color.Black,
                                                ),
                                                blendMode = BlendMode.DstIn,
                                            )
                                        }
                                        .horizontalScroll(songRowScroll)
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    movie.songs.forEachIndexed { idx, s ->
                                        SongThumbCard(idx, s, Modifier.width(152.dp))
                                    }
                                }
                            }
                        }
                    }
                    }
                }
            }

            if (isCompact) {
                Column(
                    modifier = Modifier.fillMaxWidth().zIndex(50f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    PosterColumn()
                    InfoColumn(Modifier.fillMaxWidth())
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = heroMinHeight)
                        .zIndex(50f),
                    horizontalArrangement = Arrangement.spacedBy(38.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isLeftFocus) {
                        InfoColumn(Modifier.weight(1f))
                        PosterColumn()
                    } else {
                        PosterColumn()
                        InfoColumn(Modifier.weight(1f))
                    }
                }
            }

                if (!com.prosperity.soundtrack.isWebPlatform) {
                    Spacer(Modifier.height(36.dp))

                    // Comments Section (on next screen when scrolling down) — single card level, concentric inner panels
                    var commentFocused by remember { mutableStateOf(false) }
                    val commentBorder by animateColorAsState(
                        targetValue = if (commentFocused) AppColors.Accent.copy(alpha = 0.7f) else AppColors.BorderSoft,
                        animationSpec = tween(180),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(AppColors.Card)
                            .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(24.dp))
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text("Feedback & Comments", color = AppColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0x660B0C14))
                                .border(1.dp, commentBorder, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (commentText.isEmpty()) {
                                Text(
                                    "Write feedback (e.g. Hindi cover needs update)...",
                                    color = AppColors.Muted,
                                    fontSize = 13.sp,
                                )
                            }
                            BasicTextField(
                                value = commentText,
                                onValueChange = { if (it.length <= 500) commentText = it },
                                singleLine = true,
                                textStyle = TextStyle(color = AppColors.Text, fontSize = 13.sp),
                                cursorBrush = SolidColor(AppColors.Accent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { commentFocused = it.isFocused },
                            )
                        }
                        GlassButton(
                            text = "Comment",
                            onClick = {
                                val t = commentText.trim()
                                if (t.isNotBlank()) {
                                    onSubmitComment(t)
                                    commentText = ""
                                }
                            },
                        )
                    }

                    if (commentsLoading) {
                        Text("Loading comments...", color = AppColors.Muted, fontSize = 13.sp)
                    } else if (comments.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0x3D0B0C14))
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(AppColors.Accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, tint = AppColors.Accent, modifier = Modifier.size(18.dp))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("No comments yet", color = AppColors.Text, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                Text("Be the first to share feedback for this language.", color = AppColors.Muted, fontSize = 12.sp)
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            comments.forEach { c ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color(0x4D0B0C14))
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        "@${c.userLogin} · ${c.createdAt}",
                                        color = AppColors.Muted,
                                        fontSize = 12.sp,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                    )
                                    Text(c.body, color = AppColors.Text, fontSize = 13.5.sp, lineHeight = 20.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ReactionBadge("👍 ${c.up}", c.myVote == "+1") { onReactComment(c, "+1") }
                                        ReactionBadge("👎 ${c.down}", c.myVote == "-1") { onReactComment(c, "-1") }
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
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PosterLangDropdown(
    languages: List<String>,
    currentLang: String,
    alignEnd: Boolean = false,
    openUpward: Boolean = true,
    onSelectLang: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var btnHover by remember { mutableStateOf(false) }
    var menuHover by remember { mutableStateOf(false) }
    LaunchedEffect(btnHover, menuHover) {
        if (btnHover || menuHover) {
            open = true
        } else {
            delay(160)
            open = false
        }
    }
    val offsetY = with(LocalDensity.current) { 40.dp.roundToPx() }
    Box(
        modifier = Modifier
            .height(38.dp)
            .onPointerEvent(PointerEventType.Enter) { btnHover = true }
            .onPointerEvent(PointerEventType.Exit) { btnHover = false },
    ) {
        Row(
            modifier = Modifier
                .height(38.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (open) Color(0xF0172640) else AppColors.Card2)
                .border(1.dp, if (open) Color(0x88FFFFFF) else AppColors.Border, RoundedCornerShape(999.dp))
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable { open = !open }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.Language, null, tint = AppColors.Muted, modifier = Modifier.size(15.dp))
            Text(currentLang, color = AppColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text("| ${languages.size}", color = AppColors.Muted, fontSize = 12.5.sp)
            Icon(Icons.Rounded.ArrowDropDown, null, tint = AppColors.Muted, modifier = Modifier.size(16.dp))
        }
        if (open) {
            Popup(
                alignment = when {
                    openUpward && alignEnd -> Alignment.BottomEnd
                    openUpward -> Alignment.BottomStart
                    alignEnd -> Alignment.TopEnd
                    else -> Alignment.TopStart
                },
                offset = IntOffset(0, if (openUpward) -offsetY else offsetY),
                onDismissRequest = {
                    btnHover = false
                    menuHover = false
                    open = false
                },
            ) {
                Column(
                    modifier = Modifier
                        .width(175.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xF5141524))
                        .border(1.dp, AppColors.Border, RoundedCornerShape(12.dp))
                        .onPointerEvent(PointerEventType.Enter) { menuHover = true }
                        .onPointerEvent(PointerEventType.Exit) { menuHover = false }
                        .padding(vertical = 6.dp),
                ) {
                    Text(
                        "Select Language",
                        color = AppColors.Muted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                    )
                    languages.forEach { l ->
                        val itemInt = remember { MutableInteractionSource() }
                        val itemHov by itemInt.collectIsHoveredAsState()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (itemHov || l == currentLang) Color(0x28FFFFFF) else Color.Transparent)
                                .hoverable(itemInt)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable {
                                    onSelectLang(l)
                                    btnHover = false
                                    menuHover = false
                                    open = false
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(l, color = AppColors.Text, fontSize = 13.sp)
                            if (l == currentLang) Icon(Icons.Rounded.Check, contentDescription = null, tint = AppColors.Accent2, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GlassButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    )
    Row(
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(999.dp))
            .background(if (hovered) Color(0x44FFFFFF) else AppColors.Card2)
            .border(1.dp, if (hovered) Color(0x77FFFFFF) else AppColors.Border, RoundedCornerShape(999.dp))
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = AppColors.Text, modifier = Modifier.size(14.dp))
        }
        Text(text, color = AppColors.Text, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun GlassIconButton(label: String, onClick: () -> Unit) {
    val icon = when (label) {
        "←" -> Icons.Rounded.ChevronLeft
        "→" -> Icons.Rounded.ChevronRight
        else -> null
    }
    if (icon != null) {
        GlassIconButton(icon, label, onClick)
    } else {
        GlassIconButton(Icons.Rounded.Circle, label, onClick)
    }
}

@Composable
fun GlassIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    )
    Box(
        modifier = Modifier
            .size(30.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(if (hovered) Color(0x44FFFFFF) else AppColors.Card2)
            .border(1.dp, if (hovered) Color(0x77FFFFFF) else AppColors.Border, CircleShape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = AppColors.Text, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun ReactionBadge(label: String, voted: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                when {
                    voted -> Color(0x446C8CFF)
                    hovered -> Color(0x44FFFFFF)
                    else -> Color(0x33FFFFFF)
                }
            )
            .border(1.dp, if (voted) AppColors.Accent2 else if (hovered) Color(0x66FFFFFF) else AppColors.BorderSoft, RoundedCornerShape(999.dp))
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(label, color = AppColors.Text, fontSize = 11.5.sp)
    }
}
