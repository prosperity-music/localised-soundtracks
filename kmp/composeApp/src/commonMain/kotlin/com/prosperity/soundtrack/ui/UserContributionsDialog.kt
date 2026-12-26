package com.prosperity.soundtrack.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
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
                .clip(RoundedCornerShape(18.dp))
                .background(AppColors.SurfaceDark)
                .border(1.dp, AppColors.Border, RoundedCornerShape(18.dp))
                .clickable(enabled = false) {},
        ) {
            // Thank You & Live Summary Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.horizontalGradient(listOf(Color(0x336C8CFF), Color(0x228B5CF6))))
                    .padding(horizontal = 22.dp, vertical = 16.dp),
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
                                .border(1.5.dp, Color(0x66FFFFFF), CircleShape),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "Thank you for contributing, @$ghUser! ✦",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Total: ${items.size} · Applied Live: $appliedCount · Pending: $pendingCount",
                            color = AppColors.Muted,
                            fontSize = 12.sp,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton(text = "↻ Refresh", onClick = onRefresh)
                    GlassButton(text = "Close", onClick = onClose)
                }
            }

            // Requests List
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (loading) {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AppColors.Accent2, modifier = Modifier.size(28.dp))
                    }
                } else if (items.isEmpty()) {
                    Text(
                        "No submitted requests found yet for @$ghUser.",
                        color = AppColors.Muted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(12.dp),
                    )
                } else {
                    items.forEach { item ->
                        val isBeatFailed = item.state == "open" && "beat-failed" in item.labels
                        val statusColor = when {
                            item.isAppliedLive -> Color(0xFF4ADE80)
                            isBeatFailed -> AppColors.DangerText
                            item.state == "open" -> Color(0xFFFBBF24)
                            else -> AppColors.Muted
                        }
                        val statusText = when {
                            item.isAppliedLive -> "✓ Applied Live"
                            isBeatFailed -> "✕ Beat Failed"
                            item.state == "open" -> "⏳ Checking"
                            else -> "Closed"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x550A0B16))
                                .border(1.dp, if (isBeatFailed) AppColors.DangerText.copy(alpha = 0.45f) else AppColors.BorderSoft, RoundedCornerShape(12.dp))
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable { if (item.htmlUrl.isNotBlank()) onOpenIssue(item.htmlUrl) }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    "#${item.number} · ${item.title}",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (isBeatFailed && item.failReason.isNotBlank()) {
                                    Text(
                                        item.failReason,
                                        color = AppColors.DangerText,
                                        fontSize = 11.5.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                val dateStr = item.createdAt.take(10)
                                val labelStr = item.labels.joinToString(", ")
                                Text(
                                    listOfNotNull(dateStr.ifBlank { null }, labelStr.ifBlank { null }).joinToString(" · "),
                                    color = AppColors.Muted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (isBeatFailed && item.body.contains("```json")) {
                                    GlassButton(
                                        text = "↻ Fix & Reapply",
                                        onClick = { onReapply(item) },
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(statusColor.copy(alpha = 0.16f))
                                        .border(1.dp, statusColor.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(statusText, color = statusColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
