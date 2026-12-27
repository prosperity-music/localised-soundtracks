package com.prosperity.soundtrack.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.ModalBg),
    ) {
        if (wideUrl.isNotBlank()) {
            AsyncImage(
                model = wideUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = wideAlign,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0x2210141E), Color(0x6610141E), Color(0xEA10141E)),
                        )
                    )
                    .background(
                        if (isLeftFocus) {
                            Brush.horizontalGradient(listOf(Color(0x2E0E131E), Color(0x880E131E), Color(0xDC0E131E)))
                        } else {
                            Brush.horizontalGradient(listOf(Color(0xDC0E131E), Color(0x880E131E), Color(0x2E0E131E)))
                        }
                    ),
            )
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val heroMinHeight = (maxHeight - 110.dp).coerceAtLeast(480.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 40.dp, vertical = 22.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassButton(text = "Back", icon = Icons.Rounded.ChevronLeft, onClick = onClose)
                }

            @Composable
            fun SongPosterColumn() {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(330.dp)
                            .aspectRatio(2f / 3f)
                            .onGloballyPositioned { onHeroPosterBounds(it.boundsInRoot()) }
                            .graphicsLayer { alpha = if (hideHeroPoster) 0f else 1f }
                            .clip(RoundedCornerShape(14.dp))
                            .background(AppColors.Card2)
                            .border(1.dp, AppColors.Border, RoundedCornerShape(14.dp))
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(enabled = coverUrl.isNotBlank()) {
                                onOpenLightbox(rawCover, rawCover, "${song.canonicalTitle} — $coverTag")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (coverUrl.isNotBlank()) {
                            AsyncImage(
                                model = coverUrl,
                                contentDescription = v.title.ifBlank { song.canonicalTitle },
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(Icons.Rounded.MusicNote, null, tint = AppColors.Muted, modifier = Modifier.size(44.dp))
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
            fun RowScope.SongInfoColumn() {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = if (isLeftFocus) Alignment.End else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(v.title.ifBlank { song.canonicalTitle }, color = AppColors.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    val dur = fmtDur(v.durationSec.takeIf { it > 0 } ?: song.approxDurationSec)
                    Text(
                        text = listOfNotNull(
                            movie.movie,
                            v.singers.ifBlank { movie.musicDirector }.ifBlank { null },
                            dur.ifBlank { null },
                        ).joinToString(" · "),
                        color = AppColors.Muted,
                        fontSize = 14.5.sp,
                    )
                    if (v.album.isNotBlank()) {
                        Text("Album: ${v.album}", color = AppColors.Muted, fontSize = 13.sp)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (v.id.isNotBlank()) InfoTag("JioSaavn: ${v.id}")
                        if (v.ytId.isNotBlank()) InfoTag("YT: ${v.ytId}")
                        val altCount = v.altIds.size + v.altYtIds.size
                        if (altCount > 0) InfoTag("Alt: $altCount")
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 6.dp),
                    ) {
                        if (!com.prosperity.soundtrack.isWebPlatform) {
                            val liked = pollIssue?.myVote == "+1"
                            val upCount = pollIssue?.uniqueUp ?: 0
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (liked) Color(0x38FF4D6D) else AppColors.Card2)
                                    .border(1.dp, if (liked) AppColors.Accent else AppColors.Border, RoundedCornerShape(999.dp))
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { onVotePoll("+1") }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Favorite,
                                    contentDescription = "Like",
                                    tint = if (liked) AppColors.Accent else AppColors.Muted,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(upCount.toString(), color = AppColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        GlassButton(text = "Share", icon = Icons.Outlined.Share, onClick = onShare)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = heroMinHeight),
                horizontalArrangement = Arrangement.spacedBy(38.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isLeftFocus) {
                    SongInfoColumn()
                    SongPosterColumn()
                } else {
                    SongPosterColumn()
                    SongInfoColumn()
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
