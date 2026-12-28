package com.prosperity.soundtrack.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.prosperity.soundtrack.data.SoundtrackApi
import com.prosperity.soundtrack.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

@Composable
fun EditArtworkDialog(
    movie: MovieEntry,
    initialLang: String?,
    onClose: () -> Unit,
    onPreviewLocal: (MovieEntry) -> Unit,
    onCopyJson: (String) -> Unit,
    onSubmitGithub: (title: String, body: String, updated: MovieEntry) -> Unit,
    embedded: Boolean = false,
    submitLabel: String = "Submit via GitHub",
    modifier: Modifier = Modifier,
) {
    val availLangs = movie.languages
    val primaryLang = availLangs.firstOrNull() ?: ""
    val fallbackLang = initialLang?.ifBlank { null } ?: primaryLang
    var activeTab by remember { mutableStateOf("phone") } // "phone" | "wide"
    var nextId by remember { mutableStateOf(100L) }
    var statusMsg by remember { mutableStateOf("Pick languages & songs (or All Remaining for movie default), then submit.") }

    val phoneSlots = remember(movie) {
        val list = mutableStateListOf<EditSlot>()
        var idGen = 1L
        val songPhoneMap = LinkedHashMap<String, Pair<MutableSet<String>, MutableSet<String>>>()
        for (song in movie.songs) {
            for (l in availLangs) {
                val u = song.versions[l]?.coverUrl?.ifBlank { null } ?: continue
                val entry = songPhoneMap.getOrPut(u) { LinkedHashSet<String>() to LinkedHashSet() }
                entry.first.add(l)
                entry.second.add(song.slug)
            }
        }
        val moviePhoneMap = LinkedHashMap<String, MutableSet<String>>()
        for (l in availLangs) {
            val u = movie.artwork?.phoneCoversByLang?.get(l)?.ifBlank { null }
                ?: (if (l == primaryLang) movie.artwork?.phoneCoverUrl?.ifBlank { null } else null)
                ?: continue
            moviePhoneMap.getOrPut(u) { LinkedHashSet() }.add(l)
        }
        if (moviePhoneMap.isEmpty() && songPhoneMap.isEmpty()) {
            list.add(
                EditSlot(
                    id = idGen++,
                    url = movie.artwork?.phoneCoverUrl ?: "",
                    langs = if (fallbackLang.isNotBlank()) setOf(fallbackLang) else emptySet(),
                    songs = setOf("__remaining__"),
                )
            )
        } else {
            for ((u, info) in songPhoneMap) {
                list.add(EditSlot(id = idGen++, url = u, langs = info.first, songs = info.second))
            }
            for ((u, ls) in moviePhoneMap) {
                list.add(EditSlot(id = idGen++, url = u, langs = ls, songs = setOf("__remaining__")))
            }
        }
        list
    }

    val wideSlots = remember(movie) {
        val list = mutableStateListOf<EditSlot>()
        var idGen = 50L
        val movieWideMap = LinkedHashMap<String, Triple<String, String, MutableSet<String>>>()
        for (l in availLangs) {
            val obj = movie.artwork?.tvWideByLang?.get(l)
            val u = obj?.url?.ifBlank { null }
                ?: (if (l == primaryLang) movie.artwork?.tvWideUrl?.ifBlank { null } else null)
                ?: continue
            val p = obj?.position?.ifBlank { null } ?: movie.artwork?.tvPosition?.ifBlank { null } ?: "center"
            val key = "$u|$p"
            movieWideMap.getOrPut(key) { Triple(u, p, LinkedHashSet()) }.third.add(l)
        }
        val songWideMap = LinkedHashMap<String, Pair<Triple<String, String, MutableSet<String>>, MutableSet<String>>>()
        for (song in movie.songs) {
            var anyLangWide = false
            for (l in availLangs) {
                val vObj = song.versions[l]
                val vu = vObj?.tvWideUrl?.ifBlank { null } ?: continue
                anyLangWide = true
                val vp = vObj.tvPosition.ifBlank { null } ?: song.tvPosition.ifBlank { null } ?: "center"
                val key = "$vu|$vp"
                val pair = songWideMap.getOrPut(key) { Triple(vu, vp, LinkedHashSet<String>()) to LinkedHashSet() }
                pair.first.third.add(l)
                pair.second.add(song.slug)
            }
            if (!anyLangWide && song.tvWideUrl.isNotBlank()) {
                val sp = song.tvPosition.ifBlank { null } ?: "center"
                val key = "${song.tvWideUrl}|$sp"
                val pair = songWideMap.getOrPut(key) { Triple(song.tvWideUrl, sp, availLangs.toMutableSet()) to LinkedHashSet() }
                pair.second.add(song.slug)
            }
        }
        if (movieWideMap.isEmpty() && songWideMap.isEmpty()) {
            list.add(
                EditSlot(
                    id = idGen++,
                    url = movie.artwork?.tvWideUrl ?: "",
                    langs = if (fallbackLang.isNotBlank()) setOf(fallbackLang) else emptySet(),
                    songs = setOf("__remaining__"),
                    position = movie.artwork?.tvPosition?.ifBlank { null } ?: "center",
                )
            )
        } else {
            for ((triple, songsSet) in songWideMap.values) {
                list.add(EditSlot(id = idGen++, url = triple.first, langs = triple.third, songs = songsSet, position = triple.second))
            }
            for (triple in movieWideMap.values) {
                list.add(EditSlot(id = idGen++, url = triple.first, langs = triple.third, songs = setOf("__remaining__"), position = triple.second))
            }
        }
        list
    }

    fun buildUpdatedMovie(): MovieEntry? {
        val urlRegex = Regex("^https://.+", RegexOption.IGNORE_CASE)
        if (phoneSlots.any { it.url.isNotBlank() && !urlRegex.matches(it.url.trim()) } ||
            wideSlots.any { it.url.isNotBlank() && !urlRegex.matches(it.url.trim()) }
        ) {
            statusMsg = "Please enter valid https:// URLs."
            return null
        }

        val newPhoneByLang = (movie.artwork?.phoneCoversByLang ?: emptyMap()).toMutableMap()
        val newWideByLang = (movie.artwork?.tvWideByLang ?: emptyMap()).toMutableMap()
        var moviePhoneUrl = movie.artwork?.phoneCoverUrl ?: ""
        var movieWideUrl = movie.artwork?.tvWideUrl ?: ""
        var moviePos = movie.artwork?.tvPosition ?: "center"
        val updatedSongs = movie.songs.map { it.copy(versions = it.versions.toMutableMap()) }.toMutableList()

        val explicitPhone = HashSet<String>()
        val remPhoneLangs = HashSet<String>()
        for (slot in phoneSlots) {
            val u = slot.url.trim()
            if (u.isBlank()) continue
            val effLangs = slot.langs.ifEmpty { if (fallbackLang.isNotBlank()) setOf(fallbackLang) else emptySet() }
            val effSongs = slot.songs.ifEmpty { setOf("__remaining__") }
            if ("__remaining__" in effSongs) {
                for (l in effLangs) {
                    remPhoneLangs.add(l)
                    if (l == primaryLang) {
                        moviePhoneUrl = u
                        newPhoneByLang.remove(l)
                    } else {
                        newPhoneByLang[l] = u
                    }
                }
            } else {
                updatedSongs.forEachIndexed { idx, s ->
                    if (s.slug in effSongs) {
                        val vers = s.versions.toMutableMap()
                        effLangs.forEach { l ->
                            vers[l]?.let { v ->
                                vers[l] = v.copy(coverUrl = u)
                                explicitPhone.add("${s.slug}|$l")
                            }
                        }
                        updatedSongs[idx] = s.copy(versions = vers)
                    }
                }
            }
        }
        updatedSongs.forEachIndexed { idx, s ->
            val vers = s.versions.toMutableMap()
            var changed = false
            for (l in remPhoneLangs) {
                if ("${s.slug}|$l" !in explicitPhone && vers[l]?.coverUrl?.isNotBlank() == true) {
                    vers[l] = vers[l]!!.copy(coverUrl = "")
                    changed = true
                }
            }
            if (changed) updatedSongs[idx] = s.copy(versions = vers)
        }

        val explicitWide = HashSet<String>()
        val remWideLangs = HashSet<String>()
        for (slot in wideSlots) {
            val u = slot.url.trim()
            if (u.isBlank()) continue
            val effLangs = slot.langs.ifEmpty { if (fallbackLang.isNotBlank()) setOf(fallbackLang) else emptySet() }
            val effSongs = slot.songs.ifEmpty { setOf("__remaining__") }
            if ("__remaining__" in effSongs) {
                for (l in effLangs) {
                    remWideLangs.add(l)
                    if (l == primaryLang) {
                        movieWideUrl = u
                        moviePos = slot.position
                        newWideByLang.remove(l)
                    } else {
                        newWideByLang[l] = WideSlot(u, slot.position)
                    }
                }
            } else {
                updatedSongs.forEachIndexed { idx, s ->
                    if (s.slug in effSongs) {
                        val vers = s.versions.toMutableMap()
                        effLangs.forEach { l ->
                            vers[l]?.let { v ->
                                vers[l] = v.copy(tvWideUrl = u, tvPosition = slot.position)
                                explicitWide.add("${s.slug}|$l")
                            }
                        }
                        updatedSongs[idx] = s.copy(tvWideUrl = u, tvPosition = slot.position, versions = vers)
                    }
                }
            }
        }

        return movie.copy(
            artwork = (movie.artwork ?: Artwork()).copy(
                phoneCoverUrl = moviePhoneUrl,
                phoneCoversByLang = newPhoneByLang,
                tvWideUrl = movieWideUrl,
                tvPosition = moviePos,
                tvWideByLang = newWideByLang,
            ),
            songs = updatedSongs,
        )
    }

    fun buildPatchBody(): String {
        val validPhone = phoneSlots.filter { it.url.isNotBlank() && (it.langs.isNotEmpty() || fallbackLang.isNotBlank()) }
        val validWide = wideSlots.filter { it.url.isNotBlank() && (it.langs.isNotEmpty() || fallbackLang.isNotBlank()) }
        val firstPhone = validPhone.firstOrNull()
        val movieWide = validWide.firstOrNull { "__remaining__" in it.songs } ?: validWide.firstOrNull()
        val payload = buildJsonObject {
            put("movie_slug", movie.movieSlug)
            put("mode", "movie")
            put("lang", fallbackLang)
            putJsonArray("phone_langs") { (firstPhone?.langs ?: setOfNotNull(fallbackLang.ifBlank { null })).forEach { add(it) } }
            putJsonArray("phone_updates") {
                validPhone.forEach { s ->
                    add(buildJsonObject {
                        put("url", s.url.trim())
                        putJsonArray("langs") { s.langs.ifEmpty { setOfNotNull(fallbackLang.ifBlank { null }) }.forEach { add(it) } }
                        putJsonArray("songs") { s.songs.ifEmpty { setOf("__remaining__") }.forEach { add(it) } }
                    })
                }
            }
            putJsonArray("wide_langs") { (movieWide?.langs ?: setOfNotNull(fallbackLang.ifBlank { null })).forEach { add(it) } }
            putJsonArray("wide_updates") {
                validWide.forEach { s ->
                    add(buildJsonObject {
                        put("url", s.url.trim())
                        putJsonArray("langs") { s.langs.ifEmpty { setOfNotNull(fallbackLang.ifBlank { null }) }.forEach { add(it) } }
                        putJsonArray("songs") { s.songs.ifEmpty { setOf("__remaining__") }.forEach { add(it) } }
                        put("position", s.position)
                    })
                }
            }
            put("phone", firstPhone?.url?.trim() ?: "")
            put("wide", movieWide?.url?.trim() ?: "")
            put("position", movieWide?.position ?: "center")
        }
        return "### Artwork Update\n\n```json\n${SoundtrackApi.json.encodeToString(payload)}\n```"
    }

    val sheetContent: @Composable () -> Unit = {
        Column(
            modifier = if (embedded) {
                modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(AppColors.SurfaceDark)
                    .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(20.dp))
            } else {
                Modifier
                    .width(780.dp)
                    .heightIn(max = 740.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppColors.SurfaceDark)
                    .border(1.dp, AppColors.Border, RoundedCornerShape(18.dp))
                    .clickable(enabled = false) {}
            },
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x0AFFFFFF))
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Edit ${movie.movie}", color = AppColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        listOfNotNull(movie.musicDirector.ifBlank { null }, fallbackLang.ifBlank { null }).joinToString(" · "),
                        color = AppColors.Muted,
                        fontSize = 12.sp,
                    )
                }
                if (!embedded) {
                    GlassButton(text = "Close", onClick = onClose)
                }
            }

            // Tabs with counts
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, AppColors.BorderSoft)
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TabChip("Phone Cover (2:3) · ${phoneSlots.size}", activeTab == "phone") { activeTab = "phone" }
                TabChip("TV Wide Banner (16:9) · ${wideSlots.size}", activeTab == "wide") { activeTab = "wide" }
            }

            // Body
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val slots = if (activeTab == "phone") phoneSlots else wideSlots

                fun pairTakenElsewhere(selfIdx: Int, lang: String, song: String): Boolean {
                    return slots.indices.any { otherIdx ->
                        if (otherIdx == selfIdx) return@any false
                        val other = slots[otherIdx]
                        val oLangs = other.langs.ifEmpty { if (fallbackLang.isNotBlank()) setOf(fallbackLang) else emptySet() }
                        lang in oLangs && song in other.songs
                    }
                }

                slots.forEachIndexed { idx, slot ->
                    SlotEditorCard(
                        index = idx,
                        slot = slot,
                        isWide = activeTab == "wide",
                        availLangs = availLangs,
                        songs = movie.songs,
                        canDelete = idx > 0,
                        isSongTaken = { sSlug ->
                            if (slot.langs.isNotEmpty()) slot.langs.any { l -> pairTakenElsewhere(idx, l, sSlug) }
                            else availLangs.isNotEmpty() && availLangs.all { l -> pairTakenElsewhere(idx, l, sSlug) }
                        },
                        isLangTaken = { l ->
                            slot.songs.isNotEmpty() && slot.songs.any { s -> pairTakenElsewhere(idx, l, s) }
                        },
                        onUpdate = { slots[idx] = it },
                        onDelete = { slots.removeAt(idx) },
                    )
                }

                val addInteraction = remember { MutableInteractionSource() }
                val addHovered by addInteraction.collectIsHoveredAsState()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (addHovered) Color(0x336C8CFF) else AppColors.Card)
                        .border(1.dp, if (addHovered) AppColors.Accent2 else AppColors.Border, RoundedCornerShape(10.dp))
                        .hoverable(addInteraction)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable {
                            nextId += 1
                            slots.add(
                                EditSlot(
                                    id = nextId,
                                    langs = if (fallbackLang.isNotBlank()) setOf(fallbackLang) else emptySet(),
                                    songs = emptySet(),
                                )
                            )
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (activeTab == "phone") "+ Add Cover URL" else "+ Add Wide URL",
                        color = AppColors.Accent2,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            // Footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x0AFFFFFF))
                    .border(1.dp, AppColors.BorderSoft)
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(statusMsg, color = AppColors.Muted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            val updated = buildUpdatedMovie() ?: return@Button
                            onPreviewLocal(updated)
                            val title = "Artwork: ${updated.movie} (${fallbackLang.ifBlank { "default" }})"
                            onSubmitGithub(title, buildPatchBody(), updated)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Accent2),
                    ) {
                        Text(submitLabel, color = Color.White, fontSize = 13.sp)
                    }
                    OutlinedButton(onClick = {
                        val updated = buildUpdatedMovie() ?: return@OutlinedButton
                        onPreviewLocal(updated)
                        onCopyJson(SoundtrackApi.json.encodeToString(updated))
                        statusMsg = "Updated movie JSON copied to clipboard!"
                    }) {
                        Text("Copy Movie JSON", color = AppColors.Text, fontSize = 13.sp)
                    }
                    if (!embedded) {
                        OutlinedButton(onClick = {
                            val updated = buildUpdatedMovie() ?: return@OutlinedButton
                            onPreviewLocal(updated)
                            statusMsg = "Preview applied locally."
                        }) {
                            Text("Preview Here", color = AppColors.Text, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }

    if (embedded) {
        sheetContent()
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xC2080912))
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            sheetContent()
        }
    }
}

@Composable
private fun TabChip(label: String, active: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                when {
                    active -> Color(0x386C8CFF)
                    hovered -> Color(0x28FFFFFF)
                    else -> Color.Transparent
                }
            )
            .border(1.dp, if (active) AppColors.Accent2 else AppColors.BorderSoft, RoundedCornerShape(999.dp))
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(label, color = AppColors.Text, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SlotEditorCard(
    index: Int,
    slot: EditSlot,
    isWide: Boolean,
    availLangs: List<String>,
    songs: List<SongEntry>,
    canDelete: Boolean,
    isSongTaken: (String) -> Boolean,
    isLangTaken: (String) -> Boolean,
    onUpdate: (EditSlot) -> Unit,
    onDelete: () -> Unit,
) {
    val hasRemaining = "__remaining__" in slot.songs
    val specificSongs = slot.songs.filter { it != "__remaining__" }
    val badgeText = when {
        hasRemaining -> "Movie Default"
        specificSongs.isNotEmpty() -> "${specificSongs.size} Song${if (specificSongs.size > 1) "s" else ""}"
        else -> "Select Songs"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x4D0D0E1A))
            .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isWide) "Wide #${index + 1}" else "Cover #${index + 1}",
                    color = AppColors.Text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = badgeText,
                    color = AppColors.Accent2,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0x286C8CFF))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            if (canDelete) {
                IconButton(onClick = onDelete, modifier = Modifier.size(28.dp).pointerHoverIcon(PointerIcon.Hand)) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete slot", tint = AppColors.DangerText)
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (slot.url.isNotBlank()) {
                AsyncImage(
                    model = tmdb(slot.url, if (isWide) "w500" else "w185"),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = if (isWide) 128.dp else 52.dp, height = if (isWide) 72.dp else 78.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(AppColors.Card),
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x660D0E1A))
                    .border(1.dp, AppColors.Border, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (slot.url.isEmpty()) {
                    Text("https://image.tmdb.org/t/p/original/...", color = AppColors.Muted, fontSize = 12.5.sp)
                }
                BasicTextField(
                    value = slot.url,
                    onValueChange = { onUpdate(slot.copy(url = it)) },
                    singleLine = true,
                    textStyle = TextStyle(color = AppColors.Text, fontSize = 12.5.sp),
                    cursorBrush = SolidColor(AppColors.Accent2),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val clipboard = LocalClipboardManager.current
            Row(
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x336C8CFF))
                    .border(1.dp, Color(0x666C8CFF), RoundedCornerShape(8.dp))
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable {
                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                        if (pasted.isNotBlank()) onUpdate(slot.copy(url = pasted))
                    }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste", tint = Color(0xFFD6E0FF), modifier = Modifier.size(15.dp))
                Text("Paste", color = Color(0xFFD6E0FF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (availLangs.size > 1) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Languages:", color = AppColors.Muted, fontSize = 11.5.sp)
                availLangs.forEach { l ->
                    val checked = l in slot.langs
                    val disabled = !checked && isLangTaken(l)
                    SelectableChip(l, checked, enabled = !disabled) {
                        val next = if (checked) slot.langs - l else slot.langs + l
                        onUpdate(slot.copy(langs = next))
                    }
                }
            }
        }

        if (songs.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Songs:", color = AppColors.Muted, fontSize = 11.5.sp)
                val remTaken = !hasRemaining && isSongTaken("__remaining__")
                SelectableChip("All Remaining", hasRemaining, enabled = !remTaken) {
                    val next = if (hasRemaining) emptySet() else setOf("__remaining__")
                    onUpdate(slot.copy(songs = next))
                }
                if (hasRemaining) {
                    SelectableChip("Pick Specific Songs", false) {
                        onUpdate(slot.copy(songs = emptySet()))
                    }
                }
                songs.forEach { s ->
                    val checked = s.slug in slot.songs
                    val disabled = hasRemaining || (!checked && isSongTaken(s.slug))
                    SelectableChip(s.canonicalTitle, checked, enabled = !disabled) {
                        val next = if (checked) slot.songs - s.slug else (slot.songs - "__remaining__") + s.slug
                        onUpdate(slot.copy(songs = next))
                    }
                }
            }
        }

        if (isWide) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("TV Focus:", color = AppColors.Muted, fontSize = 11.5.sp)
                listOf("left" to "Focus: Left", "center" to "Focus: Center", "right" to "Focus: Right").forEach { (pos, lbl) ->
                    SelectableChip(lbl, slot.position == pos) {
                        onUpdate(slot.copy(position = pos))
                    }
                }
            }
        }
    }
}

@Composable
fun SelectableChip(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.42f)
            .clip(RoundedCornerShape(999.dp))
            .background(
                when {
                    selected -> Color(0x446C8CFF)
                    hovered && enabled -> Color(0x36FFFFFF)
                    else -> Color(0x22FFFFFF)
                }
            )
            .border(1.dp, if (selected) AppColors.Accent2 else AppColors.BorderSoft, RoundedCornerShape(999.dp))
            .hoverable(interaction, enabled = enabled)
            .let { if (enabled) it.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick) else it }
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(label, color = AppColors.Text, fontSize = 11.5.sp)
    }
}
