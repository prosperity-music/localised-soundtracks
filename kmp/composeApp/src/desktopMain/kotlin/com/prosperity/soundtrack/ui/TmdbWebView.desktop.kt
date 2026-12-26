package com.prosperity.soundtrack.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import javafx.application.Platform
import javafx.concurrent.Worker
import javafx.embed.swing.JFXPanel
import javafx.scene.Scene
import javafx.scene.web.WebView
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.net.URLEncoder

@Composable
actual fun TmdbWebViewPane(
    initialQuery: String,
    visible: Boolean,
    onBackToLocalised: () -> Unit,
    modifier: Modifier,
) {
    val startUrl = remember(initialQuery) {
        val q = URLEncoder.encode(initialQuery.trim().ifBlank { "movie" }, "UTF-8")
        "https://www.themoviedb.org/search?query=$q"
    }
    var currentUrl by remember { mutableStateOf(startUrl) }
    var lastClickedImgUrl by remember { mutableStateOf<String?>(null) }
    var copiedNotice by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val jfxPanel = remember {
        Platform.setImplicitExit(false)
        JFXPanel().apply {
            Platform.runLater {
                val wv = WebView()
                val engine = wv.engine
                engine.userAgent =
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                engine.locationProperty().addListener { _, _, newLoc ->
                    if (!newLoc.isNullOrBlank()) {
                        javax.swing.SwingUtilities.invokeLater {
                            currentUrl = newLoc
                            if (newLoc.contains("image.tmdb.org")) {
                                lastClickedImgUrl = newLoc
                            }
                        }
                    }
                }
                engine.loadWorker.stateProperty().addListener { _, _, state ->
                    if (state == Worker.State.SUCCEEDED) {
                        try {
                            engine.executeScript(
                                """
                                (function(){
                                  if (window.__lsHooked) return;
                                  window.__lsHooked = true;
                                  function pickImg(el){
                                    if (!el) return null;
                                    var img = el.tagName === 'IMG' ? el : el.querySelector && el.querySelector('img');
                                    if (!img && el.closest) {
                                      var card = el.closest('a, .image_content, .poster, .backdrop');
                                      if (card) img = card.querySelector('img');
                                    }
                                    return img ? (img.currentSrc || img.src || '') : null;
                                  }
                                  document.addEventListener('click', function(e){
                                    var u = pickImg(e.target);
                                    if (u && u.indexOf('themoviedb.org') !== -1 || (u && u.indexOf('tmdb.org') !== -1)) {
                                      window.__lsLastImg = u;
                                    }
                                  }, true);
                                  document.addEventListener('contextmenu', function(e){
                                    var u = pickImg(e.target);
                                    if (u) window.__lsLastImg = u;
                                  }, true);
                                })();
                                """.trimIndent()
                            )
                        } catch (_: Exception) {}
                    }
                }
                engine.load(startUrl)
                wv.setOnMouseClicked {
                    try {
                        val picked = engine.executeScript("window.__lsLastImg || ''")?.toString()
                        if (!picked.isNullOrBlank()) {
                            javax.swing.SwingUtilities.invokeLater { lastClickedImgUrl = picked }
                        }
                    } catch (_: Exception) {}
                }
                scene = Scene(wv)
                webViewRef = wv
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(AppColors.SurfaceDark)
            .border(1.dp, AppColors.Border, RoundedCornerShape(18.dp)),
    ) {
        // Top WebView Bar with Localised switcher + URL + Copy Image URL helper
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF141524))
                .border(1.dp, AppColors.BorderSoft)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(AppColors.Accent2)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(onClick = onBackToLocalised)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text("← Localised", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }

            GlassIconButton("←") {
                Platform.runLater {
                    val hist = webViewRef?.engine?.history
                    if (hist != null && hist.currentIndex > 0) hist.go(-1)
                }
            }
            GlassIconButton("↻") {
                Platform.runLater { webViewRef?.engine?.reload() }
            }

            Text(
                text = currentUrl,
                color = AppColors.Muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x660A0B16))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )

            val copyTarget = lastClickedImgUrl ?: currentUrl.takeIf { it.contains("image.tmdb.org") }
            if (!copyTarget.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0x3322C55E))
                        .border(1.dp, Color(0x8822C55E), RoundedCornerShape(999.dp))
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable {
                            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(copyTarget), null)
                            copiedNotice = "Copied!"
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        copiedNotice ?: "Copy Poster URL",
                        color = Color(0xFF4ADE80),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        if (visible) {
            SwingPanel(
                factory = { jfxPanel },
                modifier = Modifier.fillMaxSize().weight(1f),
            )
        } else {
            Spacer(Modifier.fillMaxSize().weight(1f))
        }
    }
}
