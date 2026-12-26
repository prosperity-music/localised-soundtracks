package com.prosperity.soundtrack.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prosperity.soundtrack.data.SoundtrackApi

@Composable
fun InfoDialog(
    markdown: String,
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
                .width(740.dp)
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(AppColors.SurfaceDark)
                .border(1.dp, AppColors.Border, RoundedCornerShape(18.dp))
                .clickable(enabled = false) {},
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x0AFFFFFF))
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("About Localised Soundtrack", color = AppColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                GlassButton(text = "Close", onClick = onClose)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x286C8CFF))
                        .border(1.dp, Color(0x556C8CFF), RoundedCornerShape(10.dp))
                        .clickable { SoundtrackApi.openUrl("https://github.com/prosperity-music/localised-soundtracks/releases") }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "To contribute, install the Windows (.exe) or Android (.apk) app.",
                        color = Color(0xFFD6E0FF),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (markdown.isBlank()) {
                    Text("Loading info...", color = AppColors.Muted, fontSize = 13.5.sp)
                } else {
                    markdown.lines().forEach { line ->
                        val t = line.trim()
                        when {
                            t.isEmpty() -> Spacer(Modifier.height(4.dp))
                            t == "---" -> HorizontalDivider(color = AppColors.BorderSoft, modifier = Modifier.padding(vertical = 8.dp))
                            t.startsWith("# ") -> Text(t.drop(2), color = AppColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            t.startsWith("## ") -> Text(t.drop(3), color = Color(0xFFDDD6FE), fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                            else -> {
                                val display = if (t.startsWith("- ")) "• ${t.drop(2)}" else t
                                val urlMatch = Regex("\\[([^\\]]+)\\]\\((https?://[^)]+)\\)").find(display)
                                val annotated = buildAnnotatedString {
                                    var rest = display
                                    val boldRegex = Regex("\\*\\*(.+?)\\*\\*|\\[([^\\]]+)\\]\\((https?://[^)]+)\\)|`([^`]+)`")
                                    var last = 0
                                    for (m in boldRegex.findAll(rest)) {
                                        if (m.range.first > last) append(rest.substring(last, m.range.first))
                                        when {
                                            m.groupValues[1].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = AppColors.Text)) {
                                                append(m.groupValues[1])
                                            }
                                            m.groupValues[2].isNotEmpty() -> withStyle(SpanStyle(color = AppColors.Accent2, textDecoration = TextDecoration.Underline)) {
                                                append(m.groupValues[2])
                                            }
                                            m.groupValues[4].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = AppColors.Text, background = Color(0x22FFFFFF))) {
                                                append(" ${m.groupValues[4]} ")
                                            }
                                        }
                                        last = m.range.last + 1
                                    }
                                    if (last < rest.length) append(rest.substring(last))
                                }
                                Text(
                                    text = annotated,
                                    color = AppColors.Muted,
                                    fontSize = 13.5.sp,
                                    lineHeight = 20.sp,
                                    modifier = Modifier
                                        .padding(start = if (t.startsWith("- ") || Regex("^\\d+\\.\\s").containsMatchIn(t)) 12.dp else 0.dp)
                                        .let { mod ->
                                            if (urlMatch != null) mod.clickable { SoundtrackApi.openUrl(urlMatch.groupValues[2]) }
                                            else mod
                                        },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
