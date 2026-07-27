package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.JoinFull
import androidx.compose.material.icons.filled.JoinInner
import androidx.compose.material.icons.filled.JoinLeft
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.rommcart.core.model.Game
import dev.rommcart.core.util.TextUtils
import dev.rommcart.desktop.input.InputDispatcher
import dev.rommcart.desktop.input.InputEvent
import dev.rommcart.desktop.input.LocalFocusActions
import dev.rommcart.desktop.input.ScreenInputHandler
import dev.rommcart.desktop.theme.GlassPanel
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.hoverButton
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.highlightBorderColor
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.rememberInteraction

/** How the library grid is ordered. */
enum class LibrarySort(val label: String) { ALPHA("A-Z"), RECENT("Recent") }

/** Three-way boolean filter: show everything / only matches / only non-matches. */
enum class TriToggle { ALL, ONLY, NONE }

/** How a multi-select facet's chosen values combine: match any / all / none of them. */
enum class MatchMode { ANY, ALL, NONE }

/**
 * All active sort/filter selections for the Library screen. Boolean facets are tri-state (all/only/
 * none); multi-select facets carry their chosen values plus a [MatchMode] (ANY/ALL/NONE). Categories
 * are AND'd together.
 */
data class LibraryFilterState(
    val sort: LibrarySort = LibrarySort.ALPHA,
    // Direction for the A–Z sort (true = A→Z ascending, false = Z→A descending).
    val sortAscending: Boolean = true,
    val searchTerm: String = "",
    // Boolean tri-state toggles (SHOW section).
    val favorites: TriToggle = TriToggle.ALL,
    val downloaded: TriToggle = TriToggle.ALL,
    val verified: TriToggle = TriToggle.ALL,
    val retroachievements: TriToggle = TriToggle.ALL,
    val hasSaves: TriToggle = TriToggle.ALL,
    val hasSaveStates: TriToggle = TriToggle.ALL,
    // Multi-select facets + their match mode.
    val platformIds: Set<Long> = emptySet(),
    val platformMode: MatchMode = MatchMode.ANY,
    val genres: Set<String> = emptySet(),
    val genreMode: MatchMode = MatchMode.ANY,
    val franchises: Set<String> = emptySet(),
    val franchiseMode: MatchMode = MatchMode.ANY,
    val collections: Set<String> = emptySet(),
    val collectionMode: MatchMode = MatchMode.ANY,
    val companies: Set<String> = emptySet(),
    val companyMode: MatchMode = MatchMode.ANY,
    val regions: Set<String> = emptySet(),
    val regionMode: MatchMode = MatchMode.ANY,
    val languages: Set<String> = emptySet(),
    val languageMode: MatchMode = MatchMode.ANY,
    val players: Set<String> = emptySet(),
    val playerMode: MatchMode = MatchMode.ANY,
    val statuses: Set<String> = emptySet(),
    val statusMode: MatchMode = MatchMode.ANY,
) {
    /**
     * Number of active panel filters, for the "Filters (n)" chip. The quick-access Favorites and
     * Downloaded chips live in the header, so they're excluded here to avoid double-signalling.
     */
    val activeFacetCount: Int
        get() {
            val facets = listOf(platformIds, genres, franchises, collections, companies, regions, languages, players, statuses)
                .count { it.isNotEmpty() }
            val toggles = listOf(verified, retroachievements, hasSaves, hasSaveStates).count { it != TriToggle.ALL }
            return facets + toggles
        }

    /** Resets every filter but keeps the sort order/direction and search term (which live in the header). */
    fun cleared(): LibraryFilterState = LibraryFilterState(sort = sort, sortAscending = sortAscending, searchTerm = searchTerm)
}

/**
 * Saver so the full filter/sort state survives navigation (see the SaveableStateHolder in RootShell).
 * Serializes to one string with control-char separators that can't appear in real facet values.
 */
val LibraryFilterStateSaver: androidx.compose.runtime.saveable.Saver<LibraryFilterState, String> =
    androidx.compose.runtime.saveable.Saver(
        save = { f ->
            val item = Char(1).toString()
            listOf(
                f.sort.name,
                f.searchTerm,
                f.favorites.name, f.downloaded.name, f.verified.name,
                f.retroachievements.name, f.hasSaves.name, f.hasSaveStates.name,
                f.platformIds.joinToString(","), f.platformMode.name,
                f.genres.joinToString(item), f.genreMode.name,
                f.franchises.joinToString(item), f.franchiseMode.name,
                f.collections.joinToString(item), f.collectionMode.name,
                f.companies.joinToString(item), f.companyMode.name,
                f.regions.joinToString(item), f.regionMode.name,
                f.languages.joinToString(item), f.languageMode.name,
                f.players.joinToString(item), f.playerMode.name,
                f.statuses.joinToString(item), f.statusMode.name,
                f.sortAscending.toString(),
            ).joinToString(Char(2).toString())
        },
        restore = { s ->
            val p = s.split(Char(2))
            fun strSet(i: Int) = p[i].split(Char(1)).filter { it.isNotEmpty() }.toSet()
            fun tri(i: Int) = TriToggle.valueOf(p[i])
            fun mode(i: Int) = MatchMode.valueOf(p[i])
            LibraryFilterState(
                sort = LibrarySort.valueOf(p[0]),
                searchTerm = p[1],
                favorites = tri(2), downloaded = tri(3), verified = tri(4),
                retroachievements = tri(5), hasSaves = tri(6), hasSaveStates = tri(7),
                platformIds = p[8].split(",").filter { it.isNotEmpty() }.map { it.toLong() }.toSet(),
                platformMode = mode(9),
                genres = strSet(10), genreMode = mode(11),
                franchises = strSet(12), franchiseMode = mode(13),
                collections = strSet(14), collectionMode = mode(15),
                companies = strSet(16), companyMode = mode(17),
                regions = strSet(18), regionMode = mode(19),
                languages = strSet(20), languageMode = mode(21),
                players = strSet(22), playerMode = mode(23),
                statuses = strSet(24), statusMode = mode(25),
                sortAscending = p.getOrNull(26)?.toBoolean() ?: true,
            )
        },
    )

private fun List<Game>.applyTri(t: TriToggle, predicate: (Game) -> Boolean): List<Game> = when (t) {
    TriToggle.ALL -> this
    TriToggle.ONLY -> filter(predicate)
    TriToggle.NONE -> filterNot(predicate)
}

/** True if the game's [values] satisfy the [selected] set under [mode]. Empty selection matches all. */
private fun <T> facetMatches(values: Set<T>, selected: Set<T>, mode: MatchMode): Boolean = when {
    selected.isEmpty() -> true
    mode == MatchMode.ANY -> values.any { it in selected }
    mode == MatchMode.ALL -> selected.all { it in values }
    else -> values.none { it in selected } // NONE
}

private fun <T> List<Game>.applyFacet(selected: Set<T>, mode: MatchMode, values: (Game) -> Set<T>): List<Game> =
    if (selected.isEmpty()) this else filter { facetMatches(values(it), selected, mode) }

/**
 * Applies [filters] to this list, then sorts. Categories AND together; each multi-select facet
 * combines its values by its own [MatchMode]. [savesIds]/[stateIds] back the has-saves/-states toggles.
 */
fun List<Game>.applyLibraryFilters(
    filters: LibraryFilterState,
    savesIds: Set<Long> = emptySet(),
    stateIds: Set<Long> = emptySet(),
): List<Game> {
    var list = this
    if (filters.searchTerm.isNotBlank()) {
        val needle = TextUtils.normalizeSearch(filters.searchTerm)
        list = list.filter { it.searchTitle.contains(needle) }
    }
    list = list.applyTri(filters.favorites) { it.isFavorite }
    list = list.applyTri(filters.downloaded) { it.isDownloaded }
    list = list.applyTri(filters.verified) { it.hasheousId != null }
    list = list.applyTri(filters.retroachievements) { it.raId != null }
    list = list.applyTri(filters.hasSaves) { it.id in savesIds }
    list = list.applyTri(filters.hasSaveStates) { it.id in stateIds }

    list = list.applyFacet(filters.platformIds, filters.platformMode) { setOf(it.platformId) }
    list = list.applyFacet(filters.genres, filters.genreMode) { it.genreList.toSet() }
    list = list.applyFacet(filters.franchises, filters.franchiseMode) { it.franchiseList.toSet() }
    list = list.applyFacet(filters.collections, filters.collectionMode) { it.collectionList.toSet() }
    list = list.applyFacet(filters.companies, filters.companyMode) { it.companyList.toSet() }
    list = list.applyFacet(filters.regions, filters.regionMode) { it.regionList.toSet() }
    list = list.applyFacet(filters.languages, filters.languageMode) { it.languageList.toSet() }
    list = list.applyFacet(filters.players, filters.playerMode) { g -> g.players?.takeIf { it.isNotBlank() }?.let { setOf(it) } ?: emptySet() }
    list = list.applyFacet(filters.statuses, filters.statusMode) { g -> statusValues(g) }

    return when (filters.sort) {
        LibrarySort.ALPHA -> if (filters.sortAscending) list.sortedBy { it.sortTitle } else list.sortedByDescending { it.sortTitle }
        LibrarySort.RECENT -> list.sortedByDescending { it.addedAt }
    }
}

/**
 * Distinct, sorted option values available for each filter category, derived from the
 * platform-scoped but otherwise unfiltered game list so choices don't disappear as filters narrow results.
 */
class LibraryFilterOptions(games: List<Game>, showPlatform: Boolean, platformName: (Long) -> String) {
    val platforms: List<Pair<Long, String>> = if (!showPlatform) emptyList() else
        games.map { it.platformId }.distinct().map { it to platformName(it) }.sortedBy { it.second }
    val genres = games.flatMap { it.genreList }.distinct().sorted()
    val franchises = games.flatMap { it.franchiseList }.distinct().sorted()
    val collections = games.flatMap { it.collectionList }.distinct().sorted()
    val companies = games.flatMap { it.companyList }.distinct().sorted()
    val regions = games.flatMap { it.regionList }.distinct().sorted()
    val languages = games.flatMap { it.languageList }.distinct().sorted()
    val players = games.mapNotNull { it.players?.takeIf { p -> p.isNotBlank() } }.distinct().sorted()

    // The game's own status values, plus the always-available pseudo-statuses backed by boolean flags.
    val statuses = (games.mapNotNull { it.status?.takeIf { s -> s.isNotBlank() } }.distinct().sorted() +
        listOf(NOW_PLAYING, BACKLOGGED, HIDDEN)).distinct()

    companion object {
        const val NOW_PLAYING = "Now Playing"
        const val BACKLOGGED = "Backlogged"
        const val HIDDEN = "Hidden"
    }
}

/** Status-facet values for a game: its own status string plus pseudo-statuses from its boolean flags. */
private fun statusValues(g: Game): Set<String> = buildSet {
    g.status?.takeIf { it.isNotBlank() }?.let { add(it) }
    if (g.nowPlaying) add(LibraryFilterOptions.NOW_PLAYING)
    if (g.backlogged) add(LibraryFilterOptions.BACKLOGGED)
    if (g.isHidden) add(LibraryFilterOptions.HIDDEN)
}

/** Inline search box, used by the Library screen's filter bar and reused elsewhere for similar list searches. */
@Composable
fun LibrarySearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search library...",
) {
    val colors = LocalRomMCartColors.current
    val focusActions = LocalFocusActions.current
    Row(
        // heightIn(20) on the content + 8dp vertical padding matches the 36dp height of the header pills.
        modifier.clip(RoundedCornerShape(Tokens.RadiusPill)).background(colors.surface)
            .border(1.dp, colors.outline, RoundedCornerShape(Tokens.RadiusPill))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).heightIn(min = 20.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, color = colors.onFaint, fontSize = Tokens.FontSm)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = colors.onBase, fontSize = Tokens.FontSm),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focusActions.textInputFocused = it.isFocused },
            )
        }
        // Clear button, shown only once something is typed.
        if (value.isNotEmpty()) {
            Icon(
                Icons.Filled.Close,
                contentDescription = "Clear search",
                tint = colors.onMuted,
                modifier = Modifier.padding(start = 6.dp).size(18.dp).clip(CircleShape).hoverButton { onValueChange("") },
            )
        }
    }
}

/**
 * Persistent right-side filter panel (same shape as the Quick Settings drawer), rather than a
 * dismiss-on-click-outside popup — it stays open alongside the game grid so the user can keep
 * browsing with their filter selections visible. Toggled by the Library screen's "Filters" chip.
 */
@Composable
fun LibraryFilterPanel(
    options: LibraryFilterOptions,
    filters: LibraryFilterState,
    onChange: (LibraryFilterState) -> Unit,
    onClose: () -> Unit,
) {
    val colors = LocalRomMCartColors.current
    val focusManager = LocalFocusManager.current
    // First control to receive focus when the drawer opens, so the first d-pad press acts inside it.
    val firstFocus = remember { FocusRequester() }
    // The open drawer OWNS input (PRIORITY_MODAL): d-pad moves focus within the panel, BACK / X close it,
    // and paging/quick-menu/triggers are swallowed so the screen beneath never reacts. CONFIRM falls
    // through to the focused control's own registered action (a toggle segment, dropdown, Reset, Close).
    ScreenInputHandler(InputDispatcher.PRIORITY_MODAL) { e ->
        when (e) {
            InputEvent.UP -> { focusManager.moveFocus(FocusDirection.Up); true }
            InputEvent.DOWN -> { focusManager.moveFocus(FocusDirection.Down); true }
            InputEvent.LEFT -> { focusManager.moveFocus(FocusDirection.Left); true }
            InputEvent.RIGHT -> { focusManager.moveFocus(FocusDirection.Right); true }
            InputEvent.BACK, InputEvent.CONTEXT_MENU -> { onClose(); true }
            InputEvent.QUICK_MENU, InputEvent.START, InputEvent.PAGE_LEFT, InputEvent.PAGE_RIGHT,
            InputEvent.TRIGGER_LEFT, InputEvent.TRIGGER_RIGHT -> true
            else -> false
        }
    }
    LaunchedEffect(Unit) { withFrameNanos {}; runCatching { firstFocus.requestFocus() } }
    GlassPanel(Modifier.fillMaxHeight().width(360.dp), cornerRadius = 0.dp, containerColor = colors.panel.copy(alpha = 0.3f)) {
        // focusGroup keeps d-pad focus traversal inside the drawer rather than leaking to the grid behind it.
        Column(Modifier.fillMaxSize().focusGroup()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Tune, contentDescription = null, tint = colors.onMuted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Filters", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold)
            }
            val listState = rememberLazyListState()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(start = 20.dp, end = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    item { SectionHeader("Show") }
                    item {
                        TriToggleRow("Show favorites", Icons.Filled.Star, filters.favorites, Icons.Filled.Star, Icons.Filled.StarBorder, firstFocus = firstFocus) {
                            onChange(filters.copy(favorites = it))
                        }
                    }
                    item {
                        TriToggleRow("Show verified", Icons.Filled.Verified, filters.verified, Icons.Filled.Verified, Icons.Outlined.Verified) {
                            onChange(filters.copy(verified = it))
                        }
                    }
                    item {
                        TriToggleRow("Show Retroachievements", Icons.Filled.EmojiEvents, filters.retroachievements, Icons.Filled.EmojiEvents, Icons.Outlined.EmojiEvents) {
                            onChange(filters.copy(retroachievements = it))
                        }
                    }
                    item {
                        TriToggleRow("Has saves", Icons.Filled.Save, filters.hasSaves, Icons.Filled.Save, Icons.Outlined.Save) {
                            onChange(filters.copy(hasSaves = it))
                        }
                    }
                    item {
                        TriToggleRow("Has save states", Icons.Filled.PhotoCamera, filters.hasSaveStates, Icons.Filled.PhotoCamera, Icons.Outlined.PhotoCamera) {
                            onChange(filters.copy(hasSaveStates = it))
                        }
                    }

                    if (options.platforms.isNotEmpty()) {
                        item { SectionHeader("Platforms") }
                        item {
                            FacetDropdown("Platform", Icons.Filled.VideogameAsset, options.platforms, filters.platformIds, filters.platformMode,
                                onSelected = { onChange(filters.copy(platformIds = it)) }, onMode = { onChange(filters.copy(platformMode = it)) })
                        }
                    }

                    item { SectionHeader("Tags") }
                    item { FacetDropdown("Genre", Icons.Filled.Category, options.genres.map { it to it }, filters.genres, filters.genreMode, { onChange(filters.copy(genres = it)) }, { onChange(filters.copy(genreMode = it)) }) }
                    item { FacetDropdown("Franchise", Icons.Filled.AccountTree, options.franchises.map { it to it }, filters.franchises, filters.franchiseMode, { onChange(filters.copy(franchises = it)) }, { onChange(filters.copy(franchiseMode = it)) }) }
                    item { FacetDropdown("Collection", Icons.Filled.Bookmark, options.collections.map { it to it }, filters.collections, filters.collectionMode, { onChange(filters.copy(collections = it)) }, { onChange(filters.copy(collectionMode = it)) }) }
                    item { FacetDropdown("Company", Icons.Filled.Business, options.companies.map { it to it }, filters.companies, filters.companyMode, { onChange(filters.copy(companies = it)) }, { onChange(filters.copy(companyMode = it)) }) }
                    item { FacetDropdown("Region", Icons.Filled.Public, options.regions.map { it to it }, filters.regions, filters.regionMode, { onChange(filters.copy(regions = it)) }, { onChange(filters.copy(regionMode = it)) }) }
                    item { FacetDropdown("Language", Icons.Filled.Translate, options.languages.map { it to it }, filters.languages, filters.languageMode, { onChange(filters.copy(languages = it)) }, { onChange(filters.copy(languageMode = it)) }) }
                    item { FacetDropdown("Player count", Icons.Filled.Group, options.players.map { it to it }, filters.players, filters.playerMode, { onChange(filters.copy(players = it)) }, { onChange(filters.copy(playerMode = it)) }) }
                    item { FacetDropdown("Status", Icons.Filled.Flag, options.statuses.map { it to it }, filters.statuses, filters.statusMode, { onChange(filters.copy(statuses = it)) }, { onChange(filters.copy(statusMode = it)) }) }
                    item { Spacer(Modifier.height(8.dp)) }
                }
                androidx.compose.foundation.VerticalScrollbar(
                    adapter = androidx.compose.foundation.rememberScrollbarAdapter(listState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.onFaint.copy(alpha = 0.15f)))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val resetActive = filters != filters.cleared()
                val resetInteraction = rememberInteraction()
                val resetFocused = resetInteraction.isHighlighted()
                val pill = RoundedCornerShape(Tokens.RadiusPill)
                Row(
                    Modifier
                        .then(if (resetActive) Modifier.focusGlow(resetInteraction, pill) else Modifier)
                        .clip(pill)
                        .highlightBorder(resetActive && resetFocused, pill, Color.Transparent, 0.dp)
                        .then(if (resetActive) Modifier.focusItem(resetInteraction, onConfirm = { onChange(filters.cleared()) }) else Modifier)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = null, tint = if (resetActive) colors.onMuted else colors.onFaint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset filters", color = if (resetActive) colors.onMuted else colors.onFaint, fontSize = Tokens.FontSm)
                }
                Spacer(Modifier.weight(1f))
                // Filled primary button: hover shifts to primaryHover (the veil is invisible over primary).
                val closeInteraction = rememberInteraction()
                val closeHovered = closeInteraction.isHovered()
                val closeFocused = closeInteraction.isHighlighted()
                Box(
                    Modifier
                        .focusGlow(closeInteraction, pill)
                        .clip(pill)
                        .background(if (closeHovered) colors.primaryHover else colors.primary)
                        .then(if (closeFocused) Modifier.border(2.dp, Color.White, pill) else Modifier)
                        .focusItem(closeInteraction, onConfirm = onClose)
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                ) {
                    Text("Close", color = Color.White, fontSize = Tokens.FontSm, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text.uppercase(),
        color = LocalRomMCartColors.current.onFaint,
        fontSize = Tokens.FontXs,
        fontWeight = FontWeight.Bold,
        letterSpacing = androidx.compose.ui.unit.TextUnit(1.5f, androidx.compose.ui.unit.TextUnitType.Sp),
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp),
    )
}

/** A boolean facet row: leading icon + label, and an all/only/none segmented control. */
@Composable
private fun TriToggleRow(
    label: String,
    leadingIcon: ImageVector,
    value: TriToggle,
    onlyIcon: ImageVector,
    noneIcon: ImageVector,
    firstFocus: FocusRequester? = null,
    onChange: (TriToggle) -> Unit,
) {
    val colors = LocalRomMCartColors.current
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(leadingIcon, contentDescription = null, tint = colors.onMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = colors.onBase, fontSize = Tokens.FontMd, modifier = Modifier.weight(1f))
        SegmentedPill {
            Segment(Icons.Filled.AllInclusive, value == TriToggle.ALL, "Show all", focusRequester = firstFocus) { onChange(TriToggle.ALL) }
            Segment(onlyIcon, value == TriToggle.ONLY, "Only") { onChange(TriToggle.ONLY) }
            Segment(noneIcon, value == TriToggle.NONE, "None") { onChange(TriToggle.NONE) }
        }
    }
}

/** A labelled multi-select dropdown plus an ANY/ALL/NONE match-mode control. Renders nothing if empty. */
@Composable
private fun <T> FacetDropdown(
    label: String,
    leadingIcon: ImageVector,
    options: List<Pair<T, String>>,
    selected: Set<T>,
    mode: MatchMode,
    onSelected: (Set<T>) -> Unit,
    onMode: (MatchMode) -> Unit,
) {
    if (options.isEmpty()) return
    val colors = LocalRomMCartColors.current
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Tokens.RadiusSm)
    val summary = when {
        selected.isEmpty() -> ""
        selected.size == 1 -> options.firstOrNull { it.first in selected }?.second ?: "1 selected"
        else -> "${selected.size} selected"
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(leadingIcon, contentDescription = null, tint = colors.onMuted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = colors.onMuted, fontSize = Tokens.FontSm)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val triggerInteraction = rememberInteraction()
            val triggerFocused = triggerInteraction.isHighlighted()
            // The menu is sized to the trigger it drops out of, rather than to its own widest option.
            val density = LocalDensity.current
            var anchorWidth by remember { mutableStateOf(0) }
            Box(Modifier.weight(1f)) {
                Row(
                    Modifier.fillMaxWidth()
                        .onSizeChanged { anchorWidth = it.width }
                        .focusGlow(triggerInteraction, shape)
                        .clip(shape).background(colors.base)
                        .highlightBorder(triggerFocused, shape, colors.onFaint.copy(alpha = 0.3f))
                        .focusItem(triggerInteraction, onConfirm = { expanded = true }).padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        summary,
                        color = if (selected.isEmpty()) colors.onFaint else colors.onBase,
                        fontSize = Tokens.FontSm,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.Filled.ExpandMore, contentDescription = null, tint = colors.onMuted, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    modifier = if (anchorWidth > 0) Modifier.width(with(density) { anchorWidth.toDp() }) else Modifier,
                ) {
                    options.forEach { (key, optLabel) ->
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = key in selected, onCheckedChange = null)
                                    Text(optLabel, fontSize = Tokens.FontSm, modifier = Modifier.padding(start = 4.dp))
                                }
                            },
                            // Toggle without dismissing, so multiple values can be picked in one open.
                            onClick = { onSelected(if (key in selected) selected - key else selected + key) },
                        )
                    }
                }
            }
            SegmentedPill {
                Segment(Icons.Filled.JoinFull, mode == MatchMode.ANY, "Match any selected value") { onMode(MatchMode.ANY) }
                Segment(Icons.Filled.JoinInner, mode == MatchMode.ALL, "Match all of the selected values") { onMode(MatchMode.ALL) }
                Segment(Icons.Filled.JoinLeft, mode == MatchMode.NONE, "Match none of the selected values") { onMode(MatchMode.NONE) }
            }
        }
    }
}

/** The dark rounded track holding three [Segment]s. */
@Composable
private fun SegmentedPill(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(Tokens.RadiusPill)).background(LocalRomMCartColors.current.base)
            .border(1.dp, LocalRomMCartColors.current.onFaint.copy(alpha = 0.25f), RoundedCornerShape(Tokens.RadiusPill))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

/** One circular segment of a [SegmentedPill]: filled when selected. */
@Composable
private fun Segment(icon: ImageVector, selected: Boolean, description: String, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val focused = interaction.isHighlighted()
    Box(
        Modifier.size(32.dp)
            // Focusable (gamepad/keyboard) with the shared border + emanating glow highlight.
            .focusGlow(interaction, CircleShape)
            .clip(CircleShape)
            .background(if (selected) colors.onBase else Color.Transparent)
            .highlightBorder(focused, CircleShape, Color.Transparent, 0.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusItem(interaction, onConfirm = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (selected) colors.base else colors.onMuted,
            modifier = Modifier.size(17.dp),
        )
    }
}
