package com.prosperity.soundtrack.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import kotlin.math.exp
import kotlin.math.roundToInt
import androidx.compose.ui.window.Popup
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.prosperity.soundtrack.data.SoundtrackApi
import com.prosperity.soundtrack.model.MovieEntry
import com.prosperity.soundtrack.model.SortOption
import com.prosperity.soundtrack.model.getMovieCoverEntries
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SidebarPill(
    isTvFilter: Boolean,
    isAddMode: Boolean = false,
    isBottomBar: Boolean = false,
    ghToken: String,
    ghUser: String,
    pendingCount: Int,
    onHome: () -> Unit,
    onToggleTv: () -> Unit,
    onAddMovie: () -> Unit,
    onOpenPending: () -> Unit,
    onAuthClick: () -> Unit,
    onOpenContributions: () -> Unit = {},
    onLogoutClick: () -> Unit,
    onInfoClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLoggedIn = ghToken.isNotBlank() && ghUser.isNotBlank()
    var profileBtnHover by remember { mutableStateOf(false) }
    var profileMenuHover by remember { mutableStateOf(false) }
    var profileMenuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(profileBtnHover, profileMenuHover) {
        if (profileBtnHover || profileMenuHover) {
            profileMenuOpen = true
        } else {
            delay(180)
            profileMenuOpen = false
        }
    }
    val menuOffsetX = with(LocalDensity.current) { 52.dp.roundToPx() }
    val menuOffsetUpY = with(LocalDensity.current) { (-52).dp.roundToPx() }

    @Composable
    fun NavItems() {
        // 1. Movies
        SidebarIconButton(
            icon = Icons.Rounded.Movie,
            tooltip = "Movies",
            active = !isTvFilter && !isAddMode,
            onClick = onHome,
        )
        // 2. Singles
        SidebarIconButton(
            icon = Icons.Rounded.MusicNote,
            tooltip = "Singles",
            active = isTvFilter && !isAddMode,
            onClick = onToggleTv,
        )
        // 3. Add
        if (!com.prosperity.soundtrack.isWebPlatform) {
            SidebarIconButton(
                icon = Icons.Rounded.Add,
                tooltip = "Add Movie",
                active = isAddMode,
                onClick = onAddMovie,
            )
        }

        // Light / Dark Mode Toggle
        SidebarIconButton(
            icon = if (AppColors.isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
            tooltip = if (AppColors.isDarkTheme) "Switch to Light Mode" else "Switch to Dark Mode",
            active = false,
            onClick = { AppColors.isDarkTheme = !AppColors.isDarkTheme },
        )

        // 4. Profile (hover/tap reveals Community Artwork, Contributions, About, Logout)
        Box(
            modifier = Modifier
                .onPointerEvent(PointerEventType.Enter) { profileBtnHover = true }
                .onPointerEvent(PointerEventType.Exit) { profileBtnHover = false },
        ) {
            if (isLoggedIn) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .border(
                            1.5.dp,
                            if (profileMenuOpen) AppColors.Accent else AppColors.Border,
                            CircleShape,
                        )
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable { profileMenuOpen = !profileMenuOpen },
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = "https://github.com/${ghUser}.png?size=64",
                        contentDescription = "@$ghUser",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                SidebarIconButton(
                    icon = Icons.Outlined.Person,
                    tooltip = "Profile",
                    active = profileMenuOpen,
                    onClick = {
                        if (com.prosperity.soundtrack.isWebPlatform) profileMenuOpen = !profileMenuOpen
                        else onAuthClick()
                    },
                )
            }

            if (profileMenuOpen) {
                Popup(
                    alignment = if (isBottomBar) Alignment.TopEnd else Alignment.BottomStart,
                    offset = if (isBottomBar) IntOffset(0, menuOffsetUpY) else IntOffset(menuOffsetX, 0),
                    onDismissRequest = {
                        profileBtnHover = false
                        profileMenuHover = false
                        profileMenuOpen = false
                    },
                ) {
                    Column(
                        modifier = Modifier
                            .width(226.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(AppColors.ModalBg)
                            .border(1.dp, AppColors.Border, RoundedCornerShape(16.dp))
                            .onPointerEvent(PointerEventType.Enter) { profileMenuHover = true }
                            .onPointerEvent(PointerEventType.Exit) { profileMenuHover = false }
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = if (isLoggedIn) "@$ghUser" else "Guest",
                                color = AppColors.Text,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = if (isLoggedIn) "Signed in with GitHub" else "Sign in to contribute",
                                color = AppColors.Muted,
                                fontSize = 11.5.sp,
                            )
                        }
                        HorizontalDivider(color = AppColors.BorderSoft, modifier = Modifier.padding(vertical = 4.dp))

                        if (!com.prosperity.soundtrack.isWebPlatform) {
                            ProfileMenuItem(
                                icon = Icons.Outlined.HowToVote,
                                label = "Community Artwork",
                                badge = if (pendingCount > 0) pendingCount.toString() else null,
                                onClick = {
                                    profileMenuOpen = false
                                    profileBtnHover = false
                                    profileMenuHover = false
                                    onOpenPending()
                                },
                            )
                            ProfileMenuItem(
                                icon = Icons.Rounded.History,
                                label = "Contributions",
                                onClick = {
                                    profileMenuOpen = false
                                    profileBtnHover = false
                                    profileMenuHover = false
                                    if (isLoggedIn) onOpenContributions() else onAuthClick()
                                },
                            )
                        }
                        ProfileMenuItem(
                            icon = Icons.Outlined.Info,
                            label = "About",
                            onClick = {
                                profileMenuOpen = false
                                profileBtnHover = false
                                profileMenuHover = false
                                onInfoClick()
                            },
                        )
                        if (!com.prosperity.soundtrack.isWebPlatform) {
                            HorizontalDivider(color = AppColors.BorderSoft, modifier = Modifier.padding(vertical = 4.dp))
                            if (isLoggedIn) {
                                ProfileMenuItem(
                                    icon = Icons.AutoMirrored.Rounded.Logout,
                                    label = "Logout",
                                    isDanger = true,
                                    onClick = {
                                        profileMenuOpen = false
                                        profileBtnHover = false
                                        profileMenuHover = false
                                        onLogoutClick()
                                    },
                                )
                            } else {
                                ProfileMenuItem(
                                    icon = Icons.Outlined.Person,
                                    label = "Login with GitHub",
                                    onClick = {
                                        profileMenuOpen = false
                                        profileBtnHover = false
                                        profileMenuHover = false
                                        onAuthClick()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isBottomBar) {
        Row(
            modifier = modifier
                .height(54.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(AppColors.SidebarBg)
                .border(1.dp, AppColors.Border, RoundedCornerShape(999.dp))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            NavItems()
        }
    } else {
        Column(
            modifier = modifier
                .width(50.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(AppColors.SidebarBg)
                .border(1.dp, AppColors.Border, RoundedCornerShape(999.dp))
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NavItems()
        }
    }
}

@Composable
private fun ProfileMenuItem(
    icon: ImageVector,
    label: String,
    badge: String? = null,
    isDanger: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bg by animateColorAsState(
        targetValue = when {
            hovered && isDanger -> AppColors.DangerBg
            hovered -> Color(0x1FFFFFFF)
            else -> Color.Transparent
        },
        animationSpec = tween(140),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isDanger) AppColors.DangerText else AppColors.Muted,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                color = if (isDanger) AppColors.DangerText else AppColors.Text,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        if (!badge.isNullOrBlank()) {
            Text(
                text = badge,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                style = TextStyle(fontFeatureSettings = "tnum"),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(AppColors.Accent)
                    .padding(horizontal = 7.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun SidebarIconButton(
    icon: ImageVector,
    tooltip: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.88f
            hovered -> 1.08f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    )
    val bg by animateColorAsState(
        targetValue = when {
            active -> AppColors.Accent.copy(alpha = 0.20f)
            hovered -> Color(0x26FFFFFF)
            else -> Color.Transparent
        },
        animationSpec = tween(160),
    )
    val border by animateColorAsState(
        targetValue = when {
            active -> AppColors.Accent.copy(alpha = 0.55f)
            hovered -> Color(0x33FFFFFF)
            else -> Color.Transparent
        },
        animationSpec = tween(160),
    )
    val tint by animateColorAsState(
        targetValue = when {
            active -> AppColors.Text
            hovered -> AppColors.Text
            else -> AppColors.Muted
        },
        animationSpec = tween(160),
    )
    Box(
        modifier = Modifier
            .size(36.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(bg)
            .border(width = 1.dp, color = border, shape = CircleShape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = ripple(color = Color.White), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = tooltip,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TopHeader(
    statsText: String,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    sortBy: SortOption,
    onSortChange: (SortOption) -> Unit,
    activeLang: String,
    onLangChange: (String) -> Unit,
    langChips: List<Pair<String, Int>>,
    pendingCount: Int,
    onOpenPending: () -> Unit,
    isAddMode: Boolean = false,
    yearFilter: String = "",
    onYearFilterChange: (String) -> Unit = {},
    isMaximized: Boolean = false,
    isCompact: Boolean = false,
    onMinimize: () -> Unit = {},
    onToggleMaximize: () -> Unit = {},
    onCloseApp: () -> Unit = {},
    dragWrapper: @Composable (@Composable () -> Unit) -> Unit = { it() },
) {
    val cintarini = rememberCintariniFont()
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isAddMode) {
        if (isAddMode) {
            kotlinx.coroutines.delay(50)
            try { searchFocusRequester.requestFocus() } catch (_: Exception) {}
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(50f)
            .padding(
                start = if (isCompact) 16.dp else 96.dp,
                end = if (isCompact) 16.dp else 32.dp,
                top = if (isCompact) 12.dp else 16.dp,
                bottom = if (isCompact) 10.dp else 14.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(if (isCompact) 12.dp else 20.dp),
    ) {
        dragWrapper {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ProsperityGlassLogo(Modifier.size(width = 40.dp, height = 32.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = AppColors.Text)) {
                                append("Localised Soundtrack ")
                            }
                            withStyle(SpanStyle(fontSize = 12.5.sp, color = AppColors.Muted)) {
                                append("by ")
                            }
                            withStyle(SpanStyle(fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = AppColors.Text)) {
                                append("Prosperity")
                            }
                            withStyle(SpanStyle(fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = AppColors.Accent)) {
                                append(".")
                            }
                            withStyle(SpanStyle(fontFamily = cintarini, fontSize = 27.sp, color = AppColors.Text)) {
                                append("Music")
                            }
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!isAddMode && statsText.isNotBlank()) {
                        Text(
                            text = statsText,
                            color = AppColors.Muted,
                            fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (com.prosperity.soundtrack.isWebPlatform) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(AppColors.Accent.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "Web",
                            color = AppColors.Text,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            if (!isCompact) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!isAddMode) {
                // Search Pill
                val placeholder = when {
                    isAddMode -> "Search album (e.g. King, RRR)..."
                    activeLang == "__new__" -> "Search in New..."
                    activeLang == "all" -> "Search in All..."
                    else -> "Search in ${activeLang.replaceFirstChar { it.uppercase() }}..."
                }
                var searchFocused by remember { mutableStateOf(false) }
                val searchExpanded = searchFocused || searchQuery.isNotEmpty()
                val searchWidth by animateDpAsState(
                    targetValue = if (searchExpanded) 324.dp else 236.dp,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                )
                val searchBorder by animateColorAsState(
                    targetValue = when {
                        searchFocused -> AppColors.Accent.copy(alpha = 0.8f)
                        searchQuery.isNotEmpty() -> Color(0x44FFFFFF)
                        else -> AppColors.BorderSoft
                    },
                    animationSpec = tween(180),
                )
                val searchBg by animateColorAsState(
                    targetValue = if (searchFocused) AppColors.Card2 else AppColors.Card,
                    animationSpec = tween(180),
                )
                Row(
                    modifier = Modifier
                        .width(searchWidth)
                        .height(38.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(searchBg)
                        .border(1.dp, searchBorder, RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = if (searchFocused) AppColors.Accent else AppColors.Muted,
                        modifier = Modifier.size(16.dp),
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (searchQuery.isEmpty()) {
                            Text(placeholder, color = AppColors.Muted, fontSize = 13.sp, maxLines = 1)
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchChange,
                            singleLine = true,
                            textStyle = TextStyle(color = AppColors.Text, fontSize = 13.sp),
                            cursorBrush = SolidColor(AppColors.Accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocusRequester)
                                .onFocusChanged { searchFocused = it.isFocused },
                        )
                    }
                    AnimatedVisibility(
                        visible = searchQuery.isNotEmpty(),
                        enter = fadeIn(tween(150)) + scaleIn(tween(150)),
                        exit = fadeOut(tween(120)) + scaleOut(tween(120)),
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = AppColors.Muted,
                            modifier = Modifier.size(15.dp).pointerHoverIcon(PointerIcon.Hand).clickable { onSearchChange("") },
                        )
                    }
                }

                if (isAddMode) {
                    // 4-digit Year Filter Pill in place of Sort
                    Row(
                        modifier = Modifier
                            .width(120.dp)
                            .height(38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(AppColors.Card)
                            .border(1.dp, AppColors.Border, RoundedCornerShape(999.dp))
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (yearFilter.isEmpty()) {
                                Text("Year (2025)", color = AppColors.Muted, fontSize = 13.sp, maxLines = 1)
                            }
                            BasicTextField(
                                value = yearFilter,
                                onValueChange = { v ->
                                    val digits = v.filter { it.isDigit() }.take(4)
                                    onYearFilterChange(digits)
                                },
                                singleLine = true,
                                textStyle = TextStyle(color = AppColors.Text, fontSize = 13.sp),
                                cursorBrush = SolidColor(AppColors.Accent2),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (yearFilter.isNotEmpty()) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Clear year",
                                tint = AppColors.Muted,
                                modifier = Modifier.size(14.dp).clickable { onYearFilterChange("") },
                            )
                        }
                    }
                } else {
                var sortBtnHover by remember { mutableStateOf(false) }
                var sortMenuHover by remember { mutableStateOf(false) }
                LaunchedEffect(sortBtnHover, sortMenuHover) {
                    if (sortBtnHover || sortMenuHover) {
                        sortMenuExpanded = true
                    } else {
                        delay(160)
                        sortMenuExpanded = false
                    }
                }
                val sortOffsetY = with(LocalDensity.current) { 40.dp.roundToPx() }
                Box(
                    modifier = Modifier
                        .height(38.dp)
                        .onPointerEvent(PointerEventType.Enter) { sortBtnHover = true }
                        .onPointerEvent(PointerEventType.Exit) { sortBtnHover = false },
                ) {
                    Row(
                        modifier = Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (sortMenuExpanded) Color(0xCC18182A) else AppColors.Card)
                            .border(1.dp, if (sortMenuExpanded) Color(0x66FFFFFF) else AppColors.Border, RoundedCornerShape(999.dp))
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { sortMenuExpanded = !sortMenuExpanded }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(sortBy.label, color = AppColors.Text, fontSize = 13.sp)
                        Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = AppColors.Muted, modifier = Modifier.size(18.dp))
                    }
                    if (sortMenuExpanded) {
                        Popup(
                            alignment = Alignment.TopEnd,
                            offset = IntOffset(0, sortOffsetY),
                            onDismissRequest = {
                                sortBtnHover = false
                                sortMenuHover = false
                                sortMenuExpanded = false
                            },
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(185.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xF5141524))
                                    .border(1.dp, AppColors.Border, RoundedCornerShape(12.dp))
                                    .onPointerEvent(PointerEventType.Enter) { sortMenuHover = true }
                                    .onPointerEvent(PointerEventType.Exit) { sortMenuHover = false }
                                    .padding(vertical = 6.dp),
                            ) {
                                SortOption.entries.forEach { opt ->
                                    val itemInt = remember { MutableInteractionSource() }
                                    val itemHov by itemInt.collectIsHoveredAsState()
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(if (itemHov || opt == sortBy) Color(0x28FFFFFF) else Color.Transparent)
                                            .hoverable(itemInt)
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable {
                                                onSortChange(opt)
                                                sortBtnHover = false
                                                sortMenuHover = false
                                                sortMenuExpanded = false
                                            }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(opt.label, color = AppColors.Text, fontSize = 13.sp)
                                        if (opt == sortBy) Icon(Icons.Rounded.Check, contentDescription = null, tint = AppColors.Accent2, modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                }
                } // end if (!isAddMode)

                // Window Controls Pill (- O X) — Desktop only
                if (!com.prosperity.soundtrack.isWebPlatform) {
                    WindowControlsPill(
                        isMaximized = isMaximized,
                        onMinimize = onMinimize,
                        onToggleMaximize = onToggleMaximize,
                        onCloseApp = onCloseApp,
                    )
                }
            }
            } // end if (!isCompact)
        }
        }

        // Compact phone Row 2: full-width Search + Sort
        if (isCompact && !isAddMode) {
            val placeholder = when (activeLang) {
                "__new__" -> "Search in New..."
                "all" -> "Search movies, songs..."
                else -> "Search in ${activeLang.replaceFirstChar { it.uppercase() }}..."
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(AppColors.Card)
                        .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = AppColors.Muted, modifier = Modifier.size(16.dp))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (searchQuery.isEmpty()) {
                            Text(placeholder, color = AppColors.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchChange,
                            singleLine = true,
                            textStyle = TextStyle(color = AppColors.Text, fontSize = 13.sp),
                            cursorBrush = SolidColor(AppColors.Accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = AppColors.Muted,
                            modifier = Modifier.size(15.dp).clickable { onSearchChange("") },
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .height(38.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(AppColors.Card)
                        .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(999.dp))
                        .clickable {
                            val opts = SortOption.entries
                            onSortChange(opts[(opts.indexOf(sortBy) + 1) % opts.size])
                        }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(sortBy.label, color = AppColors.Text, fontSize = 12.5.sp)
                    Icon(Icons.Rounded.SwapVert, contentDescription = null, tint = AppColors.Muted, modifier = Modifier.size(15.dp))
                }
            }
        }

        // Centered Frosted Filter Dock (single pill dock, no floating border clutter)
        if (!isAddMode) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(AppColors.Card)
                .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(999.dp))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            langChips.forEach { (langKey, count) ->
                val isActive = langKey == activeLang
                val interaction = remember { MutableInteractionSource() }
                val hovered by interaction.collectIsHoveredAsState()
                val pressed by interaction.collectIsPressedAsState()
                val chipScale by animateFloatAsState(
                    targetValue = when {
                        pressed -> 0.94f
                        hovered && !isActive -> 1.03f
                        else -> 1f
                    },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                )
                val chipBg by animateColorAsState(
                    targetValue = when {
                        isActive -> AppColors.Text
                        hovered -> Color(0x1FFFFFFF)
                        else -> Color.Transparent
                    },
                    animationSpec = tween(180),
                )
                val labelColor by animateColorAsState(
                    targetValue = when {
                        isActive -> AppColors.BgBase
                        hovered -> AppColors.Text
                        else -> AppColors.Muted
                    },
                    animationSpec = tween(180),
                )
                val label = when (langKey) {
                    "__new__" -> "New"
                    "all" -> "All"
                    else -> langKey.replaceFirstChar { it.uppercase() }
                }
                Row(
                    modifier = Modifier
                        .graphicsLayer { scaleX = chipScale; scaleY = chipScale }
                        .clip(RoundedCornerShape(999.dp))
                        .background(chipBg)
                        .hoverable(interaction)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable { onLangChange(langKey) }
                        .padding(horizontal = 13.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = label,
                        color = labelColor,
                        fontSize = 12.5.sp,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    )
                    AnimatedVisibility(
                        visible = isActive,
                        enter = fadeIn(tween(180)) + expandHorizontally(tween(180)),
                        exit = fadeOut(tween(120)) + shrinkHorizontally(tween(120)),
                    ) {
                        Text(
                            text = count.toString(),
                            color = AppColors.BgBase.copy(alpha = 0.72f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                }
            }
        }
        }
        }
    }
}

@Composable
fun WindowControlsPill(
    isMaximized: Boolean,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onCloseApp: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(AppColors.Card)
            .border(1.dp, AppColors.Border, RoundedCornerShape(999.dp))
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        WindowCtrlBtn(label = "—", isClose = false, onClick = onMinimize)
        WindowCtrlBtn(label = if (isMaximized) "❐" else "○", isClose = false, onClick = onToggleMaximize)
        WindowCtrlBtn(label = "✕", isClose = true, onClick = onCloseApp)
    }
}

@Composable
private fun WindowCtrlBtn(
    label: String,
    isClose: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.84f
            hovered -> 1.08f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    )
    Box(
        modifier = Modifier
            .size(28.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(
                when {
                    hovered && isClose -> Color(0xCCEF4444)
                    hovered -> Color(0x33FFFFFF)
                    else -> Color.Transparent
                }
            )
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (hovered) Color.White else AppColors.Muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun ShimmerMovieGrid(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition()
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
    )
    val brush = Brush.linearGradient(
        colors = listOf(Color(0xFF191B2C), Color(0xFF282B44), Color(0xFF191B2C)),
        start = androidx.compose.ui.geometry.Offset(shift, shift * 0.4f),
        end = androidx.compose.ui.geometry.Offset(shift + 320f, shift * 0.4f + 320f),
    )
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(6),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
        userScrollEnabled = false,
        modifier = modifier,
    ) {
        items(18) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(brush)
                    .border(1.dp, AppColors.BorderSoft, RoundedCornerShape(14.dp)),
            )
        }
    }
}

@Composable
fun MovieCard(
    movie: MovieEntry,
    activeLang: String,
    hidePoster: Boolean = false,
    modifier: Modifier = Modifier,
    onBoundsChanged: (Rect) -> Unit = {},
    onClick: (Rect?, String, String?) -> Unit,
) {
    val coverEntries = remember(movie, activeLang) { getMovieCoverEntries(movie, activeLang) }
    val covers = remember(coverEntries) { coverEntries.map { it.first } }
    val pagerState = rememberPagerState(pageCount = { covers.size.coerceAtLeast(1) })
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val hoverScale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.97f
            hovered -> 1.03f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
    )
    val hoverLiftY by animateFloatAsState(
        targetValue = if (hovered && !pressed) -6f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    )
    val cardBorder by animateColorAsState(
        targetValue = if (hovered) AppColors.Accent.copy(alpha = 0.78f) else Color.Transparent,
        animationSpec = tween(180),
    )
    var cardRect by remember { mutableStateOf<Rect?>(null) }

    LaunchedEffect(covers, hovered) {
        if (hovered && covers.size > 1) {
            delay(700L)
            while (true) {
                val next = (pagerState.currentPage + 1) % covers.size
                pagerState.animateScrollToPage(
                    page = next,
                    animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
                )
                delay(2200L)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .graphicsLayer {
                scaleX = hoverScale
                scaleY = hoverScale
                translationY = hoverLiftY
                alpha = if (hidePoster) 0f else 1f
            }
            .onGloballyPositioned { coords ->
                val r = coords.boundsInRoot()
                cardRect = r
                onBoundsChanged(r)
            }
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Card)
            .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable {
                val entry = coverEntries.getOrNull(pagerState.currentPage) ?: coverEntries.firstOrNull()
                onClick(cardRect, entry?.first ?: "", entry?.second)
            },
    ) {
        if (covers.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = movie.movie,
                    color = AppColors.Muted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        } else if (covers.size == 1) {
            AsyncImage(
                model = covers[0],
                contentDescription = movie.movie,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = false,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                AsyncImage(
                    model = covers[page],
                    contentDescription = movie.movie,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Right-side animated dots
            val cur = pagerState.currentPage
            val total = covers.size
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 10.dp, end = 10.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x880B0C14))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val windowStart = (cur - 2).coerceIn(0, (total - 6).coerceAtLeast(0))
                val windowEnd = (windowStart + 6).coerceAtMost(total)
                for (i in windowStart until windowEnd) {
                    val isCur = i == cur
                    val dotW by animateDpAsState(
                        targetValue = if (isCur) 12.dp else 4.dp,
                        animationSpec = tween(220),
                    )
                    Box(
                        modifier = Modifier
                            .width(dotW)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(if (isCur) AppColors.Accent else Color(0x99CBD5E1)),
                    )
                }
            }
        }

        // Top-left 48h Recently Added pill (dot + label)
        if (com.prosperity.soundtrack.model.isRecentlyAdded(movie)) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 10.dp, start = 10.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xD90B1A14))
                    .border(1.dp, AppColors.Success.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(AppColors.Success))
                Text(
                    text = "New",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // Bottom title + metadata scrim
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0x990B0C14), Color(0xEE0B0C14)),
                    )
                )
                .padding(start = 12.dp, end = 12.dp, top = 22.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = movie.movie,
                color = Color.White,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${movie.year} · ${movie.songs.size} songs",
                    color = AppColors.Muted,
                    fontSize = 11.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                AnimatedVisibility(
                    visible = hovered && movie.languages.size > 1,
                    enter = fadeIn(tween(160)),
                    exit = fadeOut(tween(120)),
                ) {
                    Text(
                        text = "${movie.languages.size} langs",
                        color = AppColors.Accent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
            }
        }
    }
}

@Composable
fun LightboxOverlay(
    imageUrl: String?,
    originalUrl: String?,
    caption: String,
    onClose: () -> Unit,
) {
    AnimatedVisibility(
        visible = !imageUrl.isNullOrBlank(),
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xE6080912))
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = caption,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth(0.85f)
                        .clip(RoundedCornerShape(12.dp)),
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(AppColors.SurfaceDark)
                        .border(1.dp, AppColors.Border, RoundedCornerShape(999.dp))
                        .clickable(enabled = false) {}
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(caption, color = AppColors.Text, fontSize = 13.sp)
                    if (!originalUrl.isNullOrBlank()) {
                        Text(
                            text = "Open Original",
                            color = AppColors.Accent2,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { SoundtrackApi.openUrl(originalUrl) },
                        )
                    }
                    Text(
                        text = "Close",
                        color = AppColors.Muted,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable(onClick = onClose),
                    )
                }
            }
        }
    }
}

@Composable
fun ToastBanner(
    message: String?,
    isLogoutPrompt: Boolean,
    ghUser: String,
    onConfirmLogout: () -> Unit,
    onCancelLogout: () -> Unit,
) {
    AnimatedVisibility(
        visible = message != null || isLogoutPrompt,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 24.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppColors.SurfaceDark)
                    .border(1.dp, AppColors.Border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (isLogoutPrompt) {
                    Text("Log out of @$ghUser?", color = AppColors.Text, fontSize = 13.5.sp)
                    TextButton(onClick = onConfirmLogout) {
                        Text("Confirm Logout", color = AppColors.DangerText, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onCancelLogout) {
                        Text("Cancel", color = AppColors.Muted)
                    }
                } else if (message != null) {
                    Text(message, color = AppColors.Text, fontSize = 13.5.sp)
                }
            }
        }
    }
}

private const val RAIL_FISHEYE_SPREAD = 1.25f
private const val RAIL_FISHEYE_GROW = 1.45f

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AlphabetIndexRail(
    availableLetters: Set<Char>,
    onLetterSelected: (Char) -> Unit,
    modifier: Modifier = Modifier,
) {
    val letters = remember { ('A'..'Z').toList() + '#' }
    val scope = rememberCoroutineScope()
    val currentOnSelected by rememberUpdatedState(onLetterSelected)

    var railHeight by remember { mutableFloatStateOf(0f) }
    var touchY by remember { mutableFloatStateOf(0f) }
    var isPressed by remember { mutableStateOf(false) }
    var lastSelected by remember { mutableStateOf<Char?>(null) }
    val presence = remember { Animatable(0f) }

    fun resolve(raw: Char): Char? {
        if (raw in availableLetters) return raw
        val idx = letters.indexOf(raw)
        if (idx < 0) return null
        return letters.drop(idx + 1).firstOrNull { it in availableLetters }
            ?: letters.take(idx).lastOrNull { it in availableLetters }
    }

    fun selectAt(y: Float) {
        if (railHeight <= 0f) return
        val idx = ((y / railHeight).coerceIn(0f, 0.9999f) * letters.size).toInt().coerceIn(0, letters.lastIndex)
        val resolved = resolve(letters[idx])
        if (resolved != null && resolved != lastSelected) {
            lastSelected = resolved
            currentOnSelected(resolved)
        }
    }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(150.dp)
                .graphicsLayer { alpha = presence.value }
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.55f to Color.Black.copy(alpha = 0.55f),
                        1f to Color.Black.copy(alpha = 0.88f),
                    )
                ),
        )

        val density = LocalDensity.current
        val sigmaPx = with(density) { 34.dp.toPx() }
        val swingPx = with(density) { 34.dp.toPx() }

        Layout(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight(0.76f)
                .width(26.dp)
                .pointerHoverIcon(PointerIcon.Hand)
                .onSizeChanged { railHeight = it.height.toFloat() }
                .onPointerEvent(PointerEventType.Enter) { event ->
                    event.changes.firstOrNull()?.position?.y?.let { y ->
                        touchY = y
                        if (presence.targetValue != 1f) scope.launch { presence.animateTo(1f, tween(160)) }
                    }
                }
                .onPointerEvent(PointerEventType.Move) { event ->
                    event.changes.firstOrNull()?.let { ch ->
                        touchY = ch.position.y
                        if (presence.targetValue != 1f) scope.launch { presence.animateTo(1f, tween(160)) }
                        if (isPressed) selectAt(ch.position.y)
                    }
                }
                .onPointerEvent(PointerEventType.Press) { event ->
                    event.changes.firstOrNull()?.let { ch ->
                        isPressed = true
                        touchY = ch.position.y
                        lastSelected = null
                        if (presence.targetValue != 1f) scope.launch { presence.animateTo(1f, tween(160)) }
                        selectAt(ch.position.y)
                    }
                }
                .onPointerEvent(PointerEventType.Release) {
                    isPressed = false
                    lastSelected = null
                }
                .onPointerEvent(PointerEventType.Exit) {
                    isPressed = false
                    lastSelected = null
                    scope.launch {
                        presence.animateTo(0f, tween(320, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))
                    }
                },
            content = {
                letters.forEachIndexed { index, ch ->
                    val has = ch in availableLetters
                    Text(
                        text = if (ch == '#') "#" else ch.lowercase(),
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.graphicsLayer {
                            val unit = if (railHeight > 0f) railHeight / letters.size else 0f
                            val center = (index + 0.5f) * unit
                            val d = center - touchY
                            val falloff = exp(-(d / sigmaPx) * (d / sigmaPx)) * presence.value
                            translationY = RAIL_FISHEYE_SPREAD * d * falloff
                            translationX = -swingPx * falloff
                            val s = 1f + RAIL_FISHEYE_GROW * falloff
                            scaleX = s
                            scaleY = s
                            val rest = if (has) 0.62f else 0.22f
                            alpha = rest + (1f - rest) * falloff
                        },
                    )
                }
            },
        ) { measurables, constraints ->
            val loose = Constraints()
            val placeables = measurables.map { it.measure(loose) }
            val unit = if (constraints.maxHeight > 0) constraints.maxHeight.toFloat() / letters.size else 0f
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeables.forEachIndexed { i, placeable ->
                    val center = (i + 0.5f) * unit
                    placeable.place(
                        x = (constraints.maxWidth - placeable.width) / 2,
                        y = (center - placeable.height / 2f).roundToInt(),
                    )
                }
            }
        }
    }
}
