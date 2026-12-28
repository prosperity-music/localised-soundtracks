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
import androidx.compose.material.icons.rounded.History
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.prosperity.soundtrack.model.UserContribution

@Composable
fun UserContributionsDialog(
    ghUser: String,
    items: List<UserContribution>,
    loading: Boolean,
    onRefresh: () -> Unit,
    onOpenIssue: (String) -> Unit,
    onReapply: (UserContribution) -> Unit = {},
    onClose: () -> Unit,
) {
    val appliedCount = items.count { it.isAppliedLive }
    val pendingCount = items.count { it.state == "open" }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC2080912))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(680.dp)
                .heightIn(max = 660.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(AppColors.SurfaceDark)
                .border(1.dp, AppColors.Border, RoundedCornerShape(24.dp))
                .clickable(enabled = false) {},
        ) {
            // Clean Neutral Header (no generic AI gradient)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x0AFFFFFF))
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    if (ghUser.isNotBlank()) {
                        AsyncImage(
                            model = "https://github.com/$ghUser.png?size=96",
                            contentDescription = "@$ghUser",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, AppColors.Border, CircleShape),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "Contributions · @$ghUser",
                            color = AppColors.Text,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Total: ${items.size} · Live: $appliedCount · Pending: $pendingCount",
                            color = AppColors.Muted,
                            fontSize = 12.5.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton(text = "↻ Refresh", onClick = onRefresh)
                    GlassButton(text = "Close", onClick = onClose)
                }
            }

            // Requests List (borderless concentric panels)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (loading) {
                    Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AppColors.Accent, modifier = Modifier.size(28.dp))
                    }
                } else if (items.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0x4D0B0C14))
                            .padding(28.dp),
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
                            Icon(Icons.Rounded.History, contentDescription = null, tint = AppColors.Accent, modifier = Modifier.size(24.dp))
                        }
                        Text("No submitted requests yet", color = AppColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("Add a movie or artwork update to track its review status here.", color = AppColors.Muted, fontSize = 13.sp)
                    }
                } else {
                    items.forEach { item ->
                        val isBeatFailed = item.state == "open" && "beat-failed" in item.labels
                        val dotColor = when {
                            item.isAppliedLive -> AppColors.Success
                            isBeatFailed -> AppColors.DangerText
                            item.state == "open" -> Color(0xFFFBBF24)
                            else -> AppColors.Muted
                        }
                        val statusText = when {
                            item.isAppliedLive -> "Applied Live"
                            isBeatFailed -> "Beat Failed"
                            item.state == "open" -> "Checking"
                            else -> "Closed"
                        }
                        val rowInt = remember { MutableInteractionSource() }
                        val rowHov by rowInt.collectIsHoveredAsState()
                        val rowBg by animateColorAsState(
                            targetValue = if (rowHov) Color(0x88141728) else Color(0x550B0C14),
                            animationSpec = tween(160),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(rowBg)
                                .hoverable(rowInt)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable { if (item.htmlUrl.isNotBlank()) onOpenIssue(item.htmlUrl) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "#${item.number} · ${item.title}",
                                    color = AppColors.Text,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                                if (isBeatFailed && item.failReason.isNotBlank()) {
                                    Text(
                                        item.failReason,
                                        color = AppColors.DangerText,
                                        fontSize = 12.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                val dateStr = item.createdAt.take(10)
                                val labelStr = item.labels.joinToString(", ")
                                Text(
                                    listOfNotNull(dateStr.ifBlank { null }, labelStr.ifBlank { null }).joinToString(" · "),
                                    color = AppColors.Muted,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (isBeatFailed && item.body.contains("```json")) {
                                    GlassButton(
                                        text = "↻ Fix & Reapply",
                                        onClick = { onReapply(item) },
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(dotColor.copy(alpha = 0.16f))
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                                    Text(statusText, color = AppColors.Text, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
