package dev.rommcart.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Subscript
import androidx.compose.material.icons.filled.Superscript
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.rommcart.core.api.RomMNote
import dev.rommcart.core.model.Game
import dev.rommcart.desktop.app.AppState
import dev.rommcart.desktop.input.LocalFocusActions
import dev.rommcart.desktop.theme.GlassCard
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens
import dev.rommcart.desktop.ui.MarkdownText
import dev.rommcart.desktop.ui.Tooltip
import dev.rommcart.desktop.ui.hoverHighlight
import dev.rommcart.desktop.ui.isHovered
import dev.rommcart.desktop.ui.focusGlow
import dev.rommcart.desktop.ui.focusItem
import dev.rommcart.desktop.ui.highlightBorder
import dev.rommcart.desktop.ui.isHighlighted
import dev.rommcart.desktop.ui.rememberInteraction
import kotlinx.coroutines.launch

/** Which note the tab is currently editing. [NEW_NOTE_ID] is the unsaved compose card. */
private const val NEW_NOTE_ID = -1L

/** Notes longer than this many lines render collapsed (preview + "Show more") until expanded. */
private const val NOTE_COLLAPSE_LINES = 50

/**
 * The game detail view's Notes tab. Saved notes render as markdown; editing swaps the note's own card
 * into an editor in place (title, formatting toolbar, body, tags, visibility) rather than opening a
 * separate dialog, so the note stays where the user was reading it.
 */
@Composable
internal fun NotesTab(app: AppState, game: Game, onNotesLoaded: (Int) -> Unit = {}) {
    val colors = LocalRomMCartColors.current

    if (game.rommId == null) {
        Text("Notes require this game to be synced from a RomM server.", color = colors.onMuted)
        return
    }

    var notes by remember(game.id) { mutableStateOf<List<RomMNote>?>(null) }
    var error by remember(game.id) { mutableStateOf<String?>(null) }
    var reload by remember(game.id) { mutableStateOf(0) }
    var editingId by remember(game.id) { mutableStateOf<Long?>(null) }
    var saving by remember(game.id) { mutableStateOf(false) }

    LaunchedEffect(game.id, reload) {
        error = null
        app.loadNotes(game)
            // Report upward so the tab bar's badge tracks adds and deletes, not just the initial load.
            .onSuccess { notes = it; onNotesLoaded(it.size) }
            .onFailure { error = it.message ?: "Failed to load notes" }
    }

    val userId = app.currentUserId()
    val loaded = notes
    // Newest first. updatedAt is ISO-8601 from the server, so a descending string sort is chronological.
    val sorted = loaded?.sortedByDescending { it.updatedAt ?: it.createdAt ?: "" }
    val mine = sorted?.filter { it.userId == userId } ?: emptyList()
    val othersPublic = sorted?.filter { it.userId != userId && it.isPublic } ?: emptyList()

    fun save(existing: RomMNote?, draft: NoteDraft) {
        if (saving) return
        saving = true
        app.scope.launch {
            val result = if (existing != null) {
                app.updateNote(game, existing.id, draft.title, draft.content, draft.isPublic, draft.tags)
            } else {
                app.createNote(game, draft.title, draft.content, draft.isPublic, draft.tags)
            }
            result
                .onSuccess { editingId = null; reload++ }
                .onFailure { app.showToast("Save failed: ${it.message}") }
            saving = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
            Text("Notes", color = colors.onBase, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            FilterChip("Add note", false, enabled = editingId != NEW_NOTE_ID) { editingId = NEW_NOTE_ID }
        }

        // A failed load is terminal until retried — don't leave "Loading notes..." on screen forever.
        if (error != null) {
            Text(error!!, color = Tokens.Danger, fontSize = Tokens.FontSm, modifier = Modifier.padding(bottom = 8.dp))
            FilterChip("Retry", false, outlined = true) { reload++ }
        } else if (loaded == null) {
            Text("Loading notes...", color = colors.onMuted)
        } else {
            val listState = rememberLazyListState()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(end = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (editingId == NEW_NOTE_ID) {
                        item(key = "new") {
                            NoteEditorCard(
                                initial = null,
                                saving = saving,
                                onCancel = { editingId = null },
                                onSave = { draft -> save(null, draft) },
                            )
                        }
                    }
                    if (mine.isEmpty() && othersPublic.isEmpty() && editingId != NEW_NOTE_ID) {
                        item { Text("No notes yet.", color = colors.onFaint, fontSize = Tokens.FontSm) }
                    }
                    if (mine.isNotEmpty()) {
                        item { Text("My notes", color = colors.onMuted, fontSize = Tokens.FontXs, modifier = Modifier.padding(bottom = 4.dp)) }
                        items(mine, key = { "mine-${it.id}" }) { note ->
                            if (editingId == note.id) {
                                NoteEditorCard(
                                    initial = note,
                                    saving = saving,
                                    onCancel = { editingId = null },
                                    onSave = { draft -> save(note, draft) },
                                )
                            } else {
                                NoteCard(
                                    app = app,
                                    note = note,
                                    editable = true,
                                    onEdit = { editingId = note.id },
                                    onDelete = {
                                        app.scope.launch {
                                            app.deleteNote(game, note.id)
                                                .onSuccess { reload++ }
                                                .onFailure { app.showToast("Delete failed: ${it.message}") }
                                        }
                                    },
                                )
                            }
                        }
                    }
                    if (othersPublic.isNotEmpty()) {
                        item {
                            Text(
                                "Public notes from others",
                                color = colors.onMuted,
                                fontSize = Tokens.FontXs,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                            )
                        }
                        items(othersPublic, key = { "pub-${it.id}" }) { note ->
                            NoteCard(app, note, editable = false, onEdit = {}, onDelete = {})
                        }
                    }
                }
                androidx.compose.foundation.VerticalScrollbar(
                    adapter = androidx.compose.foundation.rememberScrollbarAdapter(listState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                )
            }
        }
    }
}

/** A saved note: title, markdown-rendered body, tags, and the last-updated date. */
@Composable
private fun NoteCard(app: AppState, note: RomMNote, editable: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val colors = LocalRomMCartColors.current
    // Long notes render collapsed to a preview so they don't dominate the list; a toggle in the action
    // row expands them in place. Preview is the raw markdown clipped to the first N lines.
    val lines = remember(note.content) { note.content.split('\n') }
    val collapsible = note.content.isNotBlank() && lines.size > NOTE_COLLAPSE_LINES
    var expanded by remember(note.id) { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(note.title.ifBlank { "Untitled" }, color = colors.onBase, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (note.isPublic) Text("Public", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(end = 8.dp))
                if (!editable) note.username?.let { Text(it, color = colors.onFaint, fontSize = Tokens.FontXs) }
            }
            if (note.content.isNotBlank()) {
                val preview = remember(lines) { lines.take(NOTE_COLLAPSE_LINES).joinToString("\n") }
                MarkdownText(
                    if (collapsible && !expanded) preview else note.content,
                    modifier = Modifier.padding(top = 6.dp),
                    onOpenLink = { app.openUrl(it) },
                )
            }
            if (note.tagList.isNotEmpty()) {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    note.tagList.forEach { NoteTagPill(it) }
                }
            }
            (note.updatedAt ?: note.createdAt)?.let {
                Text("Updated ${it.substringBefore('T').take(10)}", color = colors.onFaint, fontSize = Tokens.FontXs, modifier = Modifier.padding(top = 6.dp))
            }
            if (editable || collapsible) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    if (collapsible) {
                        val hidden = lines.size - NOTE_COLLAPSE_LINES
                        FilterChip(
                            if (expanded) "Show less" else "Show more ($hidden more lines)",
                            false,
                            outlined = true,
                        ) { expanded = !expanded }
                    }
                    if (editable) {
                        FilterChip("Edit", false, outlined = true, onClick = onEdit)
                        FilterChip("Delete", false, outlined = true, onClick = onDelete)
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteTagPill(text: String) {
    val colors = LocalRomMCartColors.current
    Box(Modifier.clip(RoundedCornerShape(Tokens.RadiusPill)).background(colors.surface).padding(horizontal = 8.dp, vertical = 2.dp)) {
        Text(text, color = colors.onMuted, fontSize = Tokens.FontXs)
    }
}

/** The values an editor card hands back on save. */
internal data class NoteDraft(val title: String, val content: String, val isPublic: Boolean, val tags: List<String>)

/**
 * The note card in its editing state: title, markdown toolbar, body, tags, and visibility. The body is
 * a [TextFieldValue] so the toolbar can act on the current selection.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteEditorCard(initial: RomMNote?, saving: Boolean, onCancel: () -> Unit, onSave: (NoteDraft) -> Unit) {
    val colors = LocalRomMCartColors.current
    val focusActions = LocalFocusActions.current
    var title by remember(initial?.id) { mutableStateOf(initial?.title ?: "") }
    var body by remember(initial?.id) { mutableStateOf(TextFieldValue(initial?.content ?: "")) }
    var isPublic by remember(initial?.id) { mutableStateOf(initial?.isPublic ?: false) }
    var tagText by remember(initial?.id) { mutableStateOf(initial?.tagList.orEmpty().joinToString(", ")) }
    val tags = remember(tagText) { tagText.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct() }

    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (initial == null) "New note" else "Editing note",
                color = colors.onMuted,
                fontSize = Tokens.FontXs,
                fontWeight = FontWeight.SemiBold,
            )

            NoteField(
                value = title,
                onValueChange = { title = it },
                placeholder = "Note title",
                singleLine = true,
                bold = true,
            )

            MarkdownToolbar { body = it(body) }

            // The body sits on the card's own surface so the editor reads as the note "opened up".
            Box(
                Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(Tokens.RadiusCard))
                    .background(colors.surface).padding(12.dp),
            ) {
                if (body.text.isEmpty()) {
                    Text("Write your note… markdown supported", color = colors.onFaint, fontSize = Tokens.FontSm)
                }
                BasicTextField(
                    value = body,
                    onValueChange = { body = it },
                    textStyle = TextStyle(color = colors.onBase, fontSize = Tokens.FontMd, fontFamily = FontFamily.Monospace),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .onFocusChanged { fs -> focusActions.textInputFocused = fs.isFocused },
                )
            }

            NoteField(
                value = tagText,
                onValueChange = { tagText = it },
                placeholder = "Tags — comma separated",
                singleLine = true,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Public", color = colors.onBase, fontSize = Tokens.FontSm)
                    Text("Visible to other users on this server", color = colors.onFaint, fontSize = Tokens.FontXs)
                }
                // Focusable pill treatment (resting border + accent/glow on focus), display-only Switch so
                // the pill owns the toggle. Fixed height hugs the track past the 48dp min touch target.
                val publicInteraction = rememberInteraction()
                val publicFocused = publicInteraction.isHighlighted()
                val publicShape = RoundedCornerShape(Tokens.RadiusPill)
                Box(
                    Modifier
                        .height(34.dp)
                        .focusGlow(publicInteraction, publicShape)
                        .clip(publicShape)
                        .highlightBorder(publicFocused, publicShape, colors.outline)
                        .focusItem(publicInteraction, onConfirm = { isPublic = !isPublic }),
                    contentAlignment = Alignment.Center,
                ) {
                    Switch(checked = isPublic, onCheckedChange = null)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    if (saving) "Saving…" else "Save",
                    active = false,
                    enabled = title.isNotBlank() && !saving,
                ) { onSave(NoteDraft(title, body.text, isPublic, tags)) }
                FilterChip("Cancel", false, outlined = true, onClick = onCancel)
            }
        }
    }
}

/** A single-line text input styled to match the editor card. */
@Composable
private fun NoteField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean = false,
    bold: Boolean = false,
) {
    val colors = LocalRomMCartColors.current
    val focusActions = LocalFocusActions.current
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusCard)).background(colors.surface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (value.isEmpty()) Text(placeholder, color = colors.onFaint, fontSize = Tokens.FontSm)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = TextStyle(
                color = colors.onBase,
                fontSize = Tokens.FontMd,
                fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            ),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier.fillMaxWidth().onFocusChanged { fs -> focusActions.textInputFocused = fs.isFocused },
        )
    }
}

/** A toolbar action: transforms the body's current [TextFieldValue] (selection included). */
private typealias MarkdownEdit = (TextFieldValue) -> TextFieldValue

/** Formatting bar over the note body. Each button rewrites the field around the current selection. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarkdownToolbar(onEdit: (MarkdownEdit) -> Unit) {
    val colors = LocalRomMCartColors.current
    FlowRow(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusCard)).background(colors.surface)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ToolbarButton(Icons.Filled.FormatBold, "Bold") { onEdit { it.wrap("**") } }
        ToolbarButton(Icons.Filled.FormatUnderlined, "Underline") { onEdit { it.wrap("<u>", "</u>") } }
        ToolbarButton(Icons.Filled.FormatItalic, "Italic") { onEdit { it.wrap("*") } }
        ToolbarButton(Icons.Filled.FormatStrikethrough, "Strikethrough") { onEdit { it.wrap("~~") } }

        ToolbarDivider()

        ToolbarButton(Icons.Filled.Title, "Heading") { onEdit { it.prefixLine("## ") } }
        ToolbarButton(Icons.Filled.Subscript, "Subscript") { onEdit { it.wrap("<sub>", "</sub>") } }
        ToolbarButton(Icons.Filled.Superscript, "Superscript") { onEdit { it.wrap("<sup>", "</sup>") } }
        ToolbarButton(Icons.Filled.FormatQuote, "Quote") { onEdit { it.prefixLine("> ") } }
        ToolbarButton(Icons.AutoMirrored.Filled.FormatListBulleted, "Bulleted list") { onEdit { it.prefixLine("- ") } }
        ToolbarButton(Icons.Filled.FormatListNumbered, "Numbered list") { onEdit { it.prefixLine("1. ") } }
        ToolbarButton(Icons.Filled.Checklist, "Task list") { onEdit { it.prefixLine("- [ ] ") } }

        ToolbarDivider()

        ToolbarButton(Icons.Filled.Code, "Inline code") { onEdit { it.wrap("`") } }
        ToolbarButton(Icons.Filled.DataObject, "Code block") { onEdit { it.insertBlock("```\n", "\n```") } }
        ToolbarButton(Icons.Filled.Link, "Link") { onEdit { it.link(image = false) } }
        ToolbarButton(Icons.Filled.Image, "Image") { onEdit { it.link(image = true) } }
        ToolbarButton(Icons.Filled.TableChart, "Table") { onEdit { it.insertTable() } }
    }
}

@Composable
private fun ToolbarButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = LocalRomMCartColors.current
    val interaction = rememberInteraction()
    val hovered = interaction.isHovered()
    Tooltip(label) {
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(Tokens.RadiusSm))
                .hoverHighlight(hovered)
                .hoverable(interaction)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = colors.onMuted, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
private fun ToolbarDivider() {
    val colors = LocalRomMCartColors.current
    Box(Modifier.padding(horizontal = 5.dp).width(1.dp).height(30.dp).background(colors.onFaint.copy(alpha = 0.3f)))
}

// -- Toolbar edits ----------------------------------------------------------
// Each returns a new field value with the caret left somewhere useful: inside the markers when there
// was no selection, or after the wrapped text when there was.

private fun TextFieldValue.wrap(open: String, close: String = open): TextFieldValue {
    val start = selection.min
    val end = selection.max
    val selected = text.substring(start, end)
    val updated = text.replaceRange(start, end, "$open$selected$close")
    val caret = if (selected.isEmpty()) start + open.length else end + open.length + close.length
    return TextFieldValue(updated, TextRange(caret))
}

/** Prefixes the line the caret sits on, toggling the prefix off if it's already there. */
private fun TextFieldValue.prefixLine(prefix: String): TextFieldValue {
    val lineStart = if (selection.min == 0) 0 else text.lastIndexOf('\n', selection.min - 1).let { if (it < 0) 0 else it + 1 }
    val existing = text.drop(lineStart).takeWhile { it != '\n' }
    return if (existing.startsWith(prefix)) {
        val updated = text.removeRange(lineStart, lineStart + prefix.length)
        TextFieldValue(updated, TextRange((selection.min - prefix.length).coerceAtLeast(lineStart)))
    } else {
        val updated = text.replaceRange(lineStart, lineStart, prefix)
        TextFieldValue(updated, TextRange(selection.min + prefix.length))
    }
}

/** Inserts a block around the selection, padding with blank lines so it parses as its own block. */
private fun TextFieldValue.insertBlock(open: String, close: String): TextFieldValue {
    val start = selection.min
    val end = selection.max
    val selected = text.substring(start, end)
    val leading = if (start > 0 && text[start - 1] != '\n') "\n" else ""
    val body = "$leading$open$selected$close\n"
    val updated = text.replaceRange(start, end, body)
    val caret = start + leading.length + open.length + selected.length
    return TextFieldValue(updated, TextRange(caret))
}

/** `[selection](url)` — or the image form — leaving the caret in the empty url slot. */
private fun TextFieldValue.link(image: Boolean): TextFieldValue {
    val start = selection.min
    val end = selection.max
    val selected = text.substring(start, end).ifEmpty { if (image) "alt text" else "link text" }
    val prefix = if (image) "![" else "["
    val snippet = "$prefix$selected]()"
    val updated = text.replaceRange(start, end, snippet)
    // Caret between the parentheses, ready for the url.
    return TextFieldValue(updated, TextRange(start + snippet.length - 1))
}

private fun TextFieldValue.insertTable(): TextFieldValue {
    val start = selection.min
    val leading = if (start > 0 && text[start - 1] != '\n') "\n" else ""
    val table = "$leading| Column | Column |\n| --- | --- |\n|  |  |\n"
    val updated = text.replaceRange(start, selection.max, table)
    return TextFieldValue(updated, TextRange(start + table.length))
}
