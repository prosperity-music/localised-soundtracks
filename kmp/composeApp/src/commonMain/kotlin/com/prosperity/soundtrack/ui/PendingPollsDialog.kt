package com.prosperity.soundtrack.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HowToVote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.prosperity.soundtrack.model.MovieEntry
import com.prosperity.soundtrack.model.PendingIssue
import com.prosperity.soundtrack.model.tmdb

@Composable
fun PendingPollsDialog(
    issues: List<PendingIssue>,
    movies: List<MovieEntry>,
    loading: Boolean,
    onVote: (PendingIssue, String) -> Unit,
    onOpenLightbox: (String, String, String) -> Unit,
    onClose: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC2080912))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .fillMaxHeight(0.86f)
                .clip(RoundedCornerShape(24.dp))
                .background(AppColors.ModalBg)
                .border(1.dp, AppColors.Border, RoundedCornerShape(24.dp))
                .clickable(enabled = false) {}
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Community Artwork Poll", color = AppColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Verify proposed covers before they go live.", color = AppColors.Muted, fontSize = 13.sp)
                }
                GlassButton(text = "← Back", onClick = onClose)
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (loading && issues.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AppColors.Accent, modifier = Modifier.size(28.dp))
                    }
                } else if (issues.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(AppColors.Card)
                            .padding(36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(AppColors.Accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.HowToVote, contentDescription = null, tint = AppColors.Accent, modifier = Modifier.size(24.dp))
                        }
                        Text("No pending polls", color = AppColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("All proposed artwork updates have been resolved.", color = AppColors.Muted, fontSize = 13.sp)
                    }
                } else {
                    issues.forEach { it ->
                        val p = it.patch
                        val m = movies.find { x -> x.movieSlug == p.movieSlug }
                        val s = if (m != null && p.songSlug.isNotBlank()) m.songs.find { x -> x.slug == p.songSlug } else null
                        val curPhone = if (m != null) {
                            (p.lang.takeIf { l -> l.isNotBlank() }?.let { l -> m.artwork?.phoneCoversByLang?.get(l) })
                                ?: m.artwork?.phoneCoverUrl ?: ""
                        } else ""

                        val rowInt = remember { MutableInteractionSource() }
                        val rowHov by rowInt.collectIsHoveredAsState()
                        val rowBg by animateColorAsState(
                            targetValue = if (rowHov) AppColors.Card2 else AppColors.Card,
                            animationSpec = tween(160),
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(rowBg)
                                .hoverable(rowInt)
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (curPhone.isNotBlank()) {
                                    AsyncImage(
                                        model = tmdb(curPhone, "w185"),
                                        contentDescription = "Current",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(width = 56.dp, height = 84.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable { onOpenLightbox(curPhone, curPhone, "Current Cover") },
                                    )
                                }
                                if (p.phone.isNotBlank()) {
                                    Text("→", color = AppColors.Muted, fontSize = 14.sp)
                                    AsyncImage(
                                        model = tmdb(p.phone, "w185"),
                                        contentDescription = "Proposed Phone",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(width = 56.dp, height = 84.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable { onOpenLightbox(p.phone, p.phone, "Proposed Phone (${p.lang.ifBlank { "default" }})") },
                                    )
                                }
                                if (p.wide.isNotBlank()) {
                                    AsyncImage(
                                        model = tmdb(p.wide, "w500"),
                                        contentDescription = "Proposed TV Wide",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(width = 136.dp, height = 76.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable { onOpenLightbox(p.wide, p.wide, "Proposed TV Wide") },
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "${m?.movie ?: p.movieSlug}${if (s != null) " — ${s.canonicalTitle}" else ""} (${p.lang.ifBlank { "default" }})",
                                    color = AppColors.Text,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "by @${it.userLogin} · #${it.number}",
                                    color = AppColors.Muted,
                                    fontSize = 12.5.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ReactionBadge("👍 Real ${it.uniqueUp}", it.myVote == "+1") { onVote(it, "+1") }
                                    ReactionBadge("👎 Fake ${it.uniqueDown}", it.myVote == "-1") { onVote(it, "-1") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
