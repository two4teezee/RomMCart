package dev.argosy.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.argosy.core.model.Game
import dev.argosy.core.util.TextUtils
import dev.argosy.desktop.input.LocalFocusActions
import dev.argosy.desktop.theme.GlassPanel
import dev.argosy.desktop.theme.LocalArgosyColors
import dev.argosy.desktop.theme.Tokens

/** How the library grid is ordered. */
enum class LibrarySort(val label: String) { ALPHA("A-Z"), RECENT("Recent") }

/**
 * All active sort/filter selections for the Library screen. Values within a
 * category are OR'd together (any match); categories are AND'd (all must match).
 */
data class LibraryFilterState(
    val sort: LibrarySort = LibrarySort.ALPHA,
    val favoritesOnly: Boolean = false,
    val downloadedOnly: Boolean = false,
    val searchTerm: String = "",
    val platformIds: Set<Long> = emptySet(),
    val genres: Set<String> = emptySet(),
    val franchises: Set<String> = emptySet(),
    val companies: Set<String> = emptySet(),
    val gameModes: Set<String> = emptySet(),
    val regions: Set<String> = emptySet(),
    val languages: Set<String> = emptySet(),
) {
    /** Number of category facets with at least one selection (favoritesOnly has its own chip, not counted here). */
    val activeFacetCount: Int
        get() = listOf(platformIds, genres, franchises, companies, gameModes, regions, languages).count { it.isNotEmpty() }

    fun clearFacets(): LibraryFilterState = copy(
        platformIds = emptySet(),
        genres = emptySet(),
        franchises = emptySet(),
        companies = emptySet(),
        gameModes = emptySet(),
        regions = emptySet(),
        languages = emptySet(),
    )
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
                f.favoritesOnly.toString(),
                f.downloadedOnly.toString(),
                f.searchTerm,
                f.platformIds.joinToString(","),
                f.genres.joinToString(item),
                f.franchises.joinToString(item),
                f.companies.joinToString(item),
                f.gameModes.joinToString(item),
                f.regions.joinToString(item),
                f.languages.joinToString(item),
            ).joinToString(Char(2).toString())
        },
        restore = { s ->
            val p = s.split(Char(2))
            fun strSet(i: Int) = p[i].split(Char(1)).filter { it.isNotEmpty() }.toSet()
            LibraryFilterState(
                sort = LibrarySort.valueOf(p[0]),
                favoritesOnly = p[1].toBoolean(),
                downloadedOnly = p[2].toBoolean(),
                searchTerm = p[3],
                platformIds = p[4].split(",").filter { it.isNotEmpty() }.map { it.toLong() }.toSet(),
                genres = strSet(5),
                franchises = strSet(6),
                companies = strSet(7),
                gameModes = strSet(8),
                regions = strSet(9),
                languages = strSet(10),
            )
        },
    )

/** Applies [filters] to this list, then sorts. Category filters AND together; values within a category OR together. */
fun List<Game>.applyLibraryFilters(filters: LibraryFilterState): List<Game> {
    var list = this
    if (filters.searchTerm.isNotBlank()) {
        val needle = TextUtils.normalizeSearch(filters.searchTerm)
        list = list.filter { it.searchTitle.contains(needle) }
    }
    if (filters.favoritesOnly) list = list.filter { it.isFavorite }
    if (filters.downloadedOnly) list = list.filter { it.isDownloaded }
    if (filters.platformIds.isNotEmpty()) list = list.filter { it.platformId in filters.platformIds }
    if (filters.genres.isNotEmpty()) list = list.filter { g -> g.genreList.any { it in filters.genres } }
    if (filters.franchises.isNotEmpty()) list = list.filter { g -> g.franchiseList.any { it in filters.franchises } }
    if (filters.companies.isNotEmpty()) list = list.filter { g -> g.companyList.any { it in filters.companies } }
    if (filters.gameModes.isNotEmpty()) list = list.filter { g -> g.gameModeList.any { it in filters.gameModes } }
    if (filters.regions.isNotEmpty()) list = list.filter { g -> g.regionList.any { it in filters.regions } }
    if (filters.languages.isNotEmpty()) list = list.filter { g -> g.languageList.any { it in filters.languages } }
    return when (filters.sort) {
        LibrarySort.ALPHA -> list.sortedBy { it.sortTitle }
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
    val companies = games.flatMap { it.companyList }.distinct().sorted()
    val gameModes = games.flatMap { it.gameModeList }.distinct().sorted()
    val regions = games.flatMap { it.regionList }.distinct().sorted()
    val languages = games.flatMap { it.languageList }.distinct().sorted()
}

/** Inline search box, used by the Library screen's filter bar and reused elsewhere for similar list searches. */
@Composable
fun LibrarySearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search library...",
) {
    val colors = LocalArgosyColors.current
    val focusActions = LocalFocusActions.current
    Box(
        modifier.clip(RoundedCornerShape(Tokens.RadiusPill)).background(colors.surface)
            .border(1.dp, colors.onMuted.copy(alpha = 0.4f), RoundedCornerShape(Tokens.RadiusPill))
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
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
) {
    val colors = LocalArgosyColors.current
    GlassPanel(Modifier.fillMaxHeight().width(340.dp), cornerRadius = 0.dp) {
        Column(Modifier.padding(20.dp).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Filters", color = colors.onBase, fontSize = Tokens.FontXl, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                FilterChip("Clear all", false, enabled = filters.activeFacetCount > 0) { onChange(filters.clearFacets()) }
            }
            val listState = rememberLazyListState()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(end = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (options.platforms.isNotEmpty()) {
                        item {
                            FilterCategoryDropdown("Platform", options.platforms, filters.platformIds) {
                                onChange(filters.copy(platformIds = it))
                            }
                        }
                    }
                    item { FilterCategoryDropdown("Genre", options.genres.map { it to it }, filters.genres) { onChange(filters.copy(genres = it)) } }
                    item { FilterCategoryDropdown("Franchise", options.franchises.map { it to it }, filters.franchises) { onChange(filters.copy(franchises = it)) } }
                    item { FilterCategoryDropdown("Studio", options.companies.map { it to it }, filters.companies) { onChange(filters.copy(companies = it)) } }
                    item { FilterCategoryDropdown("Game mode", options.gameModes.map { it to it }, filters.gameModes) { onChange(filters.copy(gameModes = it)) } }
                    item { FilterCategoryDropdown("Region", options.regions.map { it to it }, filters.regions) { onChange(filters.copy(regions = it)) } }
                    item { FilterCategoryDropdown("Language", options.languages.map { it to it }, filters.languages) { onChange(filters.copy(languages = it)) } }
                }
                androidx.compose.foundation.VerticalScrollbar(
                    adapter = androidx.compose.foundation.rememberScrollbarAdapter(listState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                )
            }
        }
    }
}

/** A labelled row that opens a checkbox multi-select dropdown for one filter category. Renders nothing if there are no options. */
@Composable
private fun <T> FilterCategoryDropdown(
    label: String,
    options: List<Pair<T, String>>,
    selected: Set<T>,
    onChange: (Set<T>) -> Unit,
) {
    if (options.isEmpty()) return
    val colors = LocalArgosyColors.current
    var expanded by remember { mutableStateOf(false) }

    val summary = when {
        selected.isEmpty() -> "Any"
        selected.size == 1 -> options.firstOrNull { it.first in selected }?.second ?: "1 selected"
        else -> "${selected.size} selected"
    }

    Box {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusSm))
                .clickable { expanded = true }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = colors.onBase, modifier = Modifier.weight(1f))
            Text(summary, color = if (selected.isEmpty()) colors.onFaint else colors.primary, fontSize = Tokens.FontSm)
            Icon(Icons.Filled.ExpandMore, contentDescription = null, tint = colors.onMuted, modifier = Modifier.padding(start = 4.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (key, optLabel) ->
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = key in selected, onCheckedChange = null)
                            Text(optLabel, modifier = Modifier.padding(start = 4.dp))
                        }
                    },
                    // Toggle without dismissing, so multiple values can be picked in one open.
                    onClick = { onChange(if (key in selected) selected - key else selected + key) },
                )
            }
        }
    }
}
