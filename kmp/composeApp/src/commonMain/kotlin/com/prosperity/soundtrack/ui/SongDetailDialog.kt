package com.prosperity.soundtrack.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.prosperity.soundtrack.model.*

@Composable
fun SongDetailDialog(
    movie: MovieEntry,
    song: SongEntry,
    songLang: String?,
    pollIssue: PendingIssue?,
    hideHeroPoster: Boolean = false,
    onHeroPosterBounds: (Rect) -> Unit = {},
    onSelectLang: (String) -> Unit,
    onVotePoll: (String) -> Unit,
    onShare: () -> Unit,
    onOpenLightbox: (String, String, String) -> Unit,
    onClose: () -> Unit,
) {
    val langs = remember(song) { song.versions.keys.toList() }
    val curLang = songLang ?: langs.firstOrNull() ?: ""
    val v = song.versions[curLang] ?: song.versions.values.firstOrNull() ?: SongVersion()

    val rawCover = v.coverUrl.ifBlank { null }
        ?: (curLang.takeIf { it.isNotBlank() }?.let { movie.artwork?.phoneCoversByLang?.get(it) })
        ?: movie.artwork?.phoneCoverUrl ?: ""
    val coverUrl = tmdb(rawCover, "w500")
    val coverTag = when {
        v.coverUrl.isNotBlank() -> "$curLang Song Cover"
        curLang.isNotBlank() && !movie.artwork?.phoneCoversByLang?.get(curLang).isNullOrBlank() -> "$curLang Cover"
        else -> "Movie Cover"
    }

    val langWideObj = curLang.takeIf { it.isNotBlank() }?.let { movie.artwork?.tvWideByLang?.get(it) }
    val rawWide = v.tvWideUrl.ifBlank { null }
        ?: song.tvWideUrl.ifBlank { null }
        ?: langWideObj?.url?.ifBlank { null }
        ?: movie.artwork?.tvWideUrl ?: ""
    val wideUrl = tmdb(rawWide, "w1280")
    val widePos = v.tvPosition.ifBlank { null }
        ?: song.tvPosition.ifBlank { null }
        ?: langWideObj?.position?.ifBlank { null }
        ?: movie.artwork?.tvPosition ?: "center"
    val wideAlign = when (widePos) {
        "left" -> Alignment.CenterStart
        "right" -> Alignment.CenterEnd
        else -> Alignment.Center
    }
    val isLeftFocus = widePos == "left"
    val hasDarkBackdrop = wideUrl.isNotBlank()
    val heroText = if (hasDarkBackdrop) Color(0xFFF8F9FC) else AppColors.Text
    val heroMuted = if (hasDarkBackdrop) Color(0xFFC4C9DE) else AppColors.Muted

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.ModalBg),
    ) {
        Crossfade(
            targetState = wideUrl,
            animationSpec = tween(320),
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
                        if (isLeftFocus) {
                            Brush.horizontalGradient(listOf(Color(0x2E0B0C14), Color(0x880B0C14), Color(0xE00B0C14)))
                        } else {
                            Brush.horizontalGradient(listOf(Color(0xE00B0C14), Color(0x880B0C14), Color(0x2E0B0C14)))
                        }
                    ),
            )
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isCompact = maxWidth < 680.dp
            val heroMinHeight = (maxHeight - 110.dp).coerceAtLeast(if (isCompact) 420.dp else 480.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (isCompact) 18.dp else 40.dp, vertical = if (isCompact) 16.dp else 22.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassButton(text = "Back", icon = Icons.Rounded.ChevronLeft, onClick = onClose)
                }
                if (isCompact) Spacer(Modifier.height(14.dp))

            @Composable
            fun SongPosterColumn() {
                val pInt = remember { MutableInteractionSource() }
                val pHov by pInt.collectIsHoveredAsState()
                val pScale by animateFloatAsState(
                    targetValue = if (pHov) 1.02f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                )
                val pBorder by animateColorAsState(
                    targetValue = if (pHov) AppColors.Accent.copy(alpha = 0.72f) else AppColors.Border,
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
                            .background(AppColors.Card2)
                            .border(1.dp, pBorder, RoundedCornerShape(18.dp))
                            .hoverable(pInt)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(enabled = coverUrl.isNotBlank()) {
                                onOpenLightbox(rawCover, rawCover, "${song.canonicalTitle} — $coverTag")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Crossfade(
                            targetState = coverUrl,
                            animationSpec = tween(260),
                            modifier = Modifier.fillMaxSize(),
                        ) { targetCover ->
                            if (targetCover.isNotBlank()) {
                                AsyncImage(
                                    model = targetCover,
                                    contentDescription = v.title.ifBlank { song.canonicalTitle },
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.MusicNote, null, tint = AppColors.Muted, modifier = Modifier.size(44.dp))
                                }
                            }
                        }
                    }

                    if (langs.isNotEmpty()) {
                        PosterLangDropdown(
                            languages = langs,
                            currentLang = curLang,
                            alignEnd = isLeftFocus,
                            openUpward = true,
                            onSelectLang = onSelectLang,
                        )
                    }
                }
            }

            @Composable
            fun SongInfoColumn(infoMod: Modifier = Modifier) {
                Column(
                    modifier = infoMod,
                    horizontalAlignment = if (isLeftFocus && !isCompact) Alignment.End else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = v.title.ifBlank { song.canonicalTitle },
                        color = heroText,
                        fontSize = 32.sp,
                        lineHeight = 38.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    val dur = fmtDur(v.durationSec.takeIf { it > 0 } ?: song.approxDurationSec)
                    Text(
                        text = listOfNotNull(
                            movie.movie,
                            v.singers.ifBlank { movie.musicDirector }.ifBlank { null },
                            dur.ifBlank { null },
                        ).joinToString(" · "),
                        color = heroMuted,
                        fontSize = 14.5.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    if (v.album.isNotBlank()) {
                        Text("Album: ${v.album}", color = heroMuted, fontSize = 13.sp)
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(AppColors.Card)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (v.id.isNotBlank()) {
                            Text("JioSaavn · ${v.id}", color = AppColors.Muted, fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                        }
                        if (v.ytId.isNotBlank()) {
                            Text("YT · ${v.ytId}", color = AppColors.Muted, fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                        }
                        val altCount = v.altIds.size + v.altYtIds.size
                        if (altCount > 0) {
                            Text("+$altCount alt", color = AppColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, style = TextStyle(fontFeatureSettings = "tnum"))
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 6.dp),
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
                        }
                        GlassButton(text = "Share", icon = Icons.Outlined.Share, onClick = onShare)
                    }
                }
            }

            if (isCompact) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    SongPosterColumn()
                    SongInfoColumn(Modifier.fillMaxWidth())
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = heroMinHeight),
                    horizontalArrangement = Arrangement.spacedBy(38.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isLeftFocus) {
                        SongInfoColumn(Modifier.weight(1f))
                        SongPosterColumn()
                    } else {
                        SongPosterColumn()
                        SongInfoColumn(Modifier.weight(1f))
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun InfoTag(text: String) {
    Text(
        text = text,
        color = AppColors.Muted,
        fontSize = 12.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x440D0E1A))
            .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}
