package dev.rommcart.core.emulator

import java.io.File

/**
 * Reads `retroarch.cfg` the way RetroArch's own parser reads it.
 *
 * This is not "key = value with optional quotes". RetroArch's grammar
 * ([config_file.c](https://github.com/libretro/RetroArch/blob/master/libretro-common/file/config_file.c))
 * has edges that a naive reader gets confidently wrong, and a wrong answer here is worse than no answer:
 * we would write a save to a path the emulator never uses. The two that bite hardest:
 *
 *  - A key is a run of `isgraph()` characters, and the next non-whitespace character after it must be `=`.
 *    Since `=` is itself a graph character, `savefile_directory="/x"` written tight scans as a single key
 *    named `savefile_directory="/x"` with no `=` behind it — RetroArch **drops the line** and the setting
 *    keeps its default. Reading it as a path would attest a directory this emulator never saves to.
 *  - The **first** occurrence of a duplicate key wins, not the last.
 *
 * Ported against the same upstream revision (`a79435a`) that
 * [emu-atlas](https://github.com/danielcopper/emu-atlas) (MIT) ports in `atlas/retroarch_cfg.py`, whose
 * line citations this file carries forward. Consumed by [RetroArchCoreFolders].
 */
object RetroArchConfig {

    private const val COMMENT = '#'
    private const val QUOTE = '"'
    private const val NUL = '\u0000'
    private const val WHITESPACE = " \t\r\n"

    /** A line RetroArch's parser refuses. It sets nothing there, so it sets nothing here either. */
    data class DroppedLine(val key: String, val line: String)

    /** One cfg text as RetroArch reads it: the settings it makes, and the lines it silently drops. */
    data class Parsed(
        val values: Map<String, String>,
        val dropped: List<DroppedLine> = emptyList(),
    ) {
        operator fun get(key: String): String? = values[key]
    }

    val EMPTY = Parsed(emptyMap())

    /** Parses [file], or returns null when it can't be read — callers fall back rather than guess. */
    fun parse(file: File): Parsed? =
        runCatching { parseText(file.readText()) }.getOrNull()

    /**
     * `config_file_parse_line` (`config_file.c:524-632`), one line at a time, split on `\n` alone as the
     * C loop does.
     *
     * Nothing past the first NUL is read: the C parses a NUL-terminated buffer and cuts each line with
     * `strchr(line, '\n')`, which stops at the NUL (`config_file.c:461-517`). A cfg NUL-padded by an
     * unclean shutdown therefore sets only what stands before the padding.
     */
    fun parseText(text: String): Parsed {
        val readable = text.substringBefore(NUL)
        val values = LinkedHashMap<String, String>()
        val dropped = mutableListOf<DroppedLine>()

        for (rawLine in readable.split("\n")) {
            val (stripped, isComment) = stripComment(rawLine)
            if (isComment) continue

            val line = stripped.trimStart(*WHITESPACE.toCharArray())
            val key = graphRun(line)
            if (key.isEmpty()) continue

            val rest = line.substring(key.length).trimStart(*WHITESPACE.toCharArray())
            if (!rest.startsWith('=')) {
                // The line aims at a setting but sets nothing. Record what it aimed at so a support case
                // can explain why the file and our answer disagree.
                val aimedAt = key.substringBefore('=')
                if (aimedAt.isNotEmpty()) dropped += DroppedLine(aimedAt, rawLine.trim())
                continue
            }
            // First occurrence wins (config_file.c:496-507 maps a key only when not already present).
            values.putIfAbsent(key, extractValue(rest.substring(1)))
        }
        return Parsed(values, dropped)
    }

    /**
     * `config_file_strip_comment` (`config_file.c:159-206`).
     *
     * Only the first two quotes of the whole line are weighed against the first `#`, before any key/value
     * split: when the literal they open closes *after* the `#`, the `#` is inside a string and the line
     * stands. A `#` in column zero makes the whole line a comment — the raw line is deliberately not
     * trimmed first, because RetroArch reads `include`/`reference` directives there.
     */
    private fun stripComment(line: String): Pair<String, Boolean> {
        val comment = line.indexOf(COMMENT)
        if (comment < 0) return line to false
        if (comment == 0) return "" to true
        val literalStart = line.indexOf(QUOTE)
        if (literalStart in 0 until comment && line.indexOf(QUOTE, literalStart + 1) > comment) {
            return line to false
        }
        return line.substring(0, comment) to false
    }

    /**
     * `config_file_extract_value` (`config_file.c:208-260`).
     *
     * A quoted value ends at the *next* quote; a missing closing quote is not an error, the rest of the
     * line is the value. An unquoted value ends at the first non-graph character, so an unquoted
     * `/mnt/my saves` is `/mnt/my`. An empty value is still a value — the key is set, to `""`.
     */
    private fun extractValue(text: String): String {
        val value = text.trimStart(*WHITESPACE.toCharArray())
        if (!value.startsWith(QUOTE)) return graphRun(value)
        val end = value.indexOf(QUOTE, 1)
        return if (end < 0) value.substring(1) else value.substring(1, end)
    }

    /**
     * `isgraph` in the C locale: printable ASCII, space excluded. Bytes outside ASCII are not graph
     * characters there, so a run ends at the first one (`config_file.c:249`, `:600`).
     */
    private fun graphRun(text: String): String {
        val end = text.indexOfFirst { it < '!' || it > '~' }
        return if (end < 0) text else text.substring(0, end)
    }

    /**
     * RetroArch's boolean vocabulary — null when the value is outside it.
     *
     * `config_get_bool` accepts exactly `1`, `true`, `0` and `false`, case-sensitively, and reports
     * failure for anything else (`config_file.c:1227-1262`); the loop that applies boolean settings then
     * writes nothing (`configuration.c:6412-6417`), so the setting keeps the value it already had.
     * `"TRUE"` and `"yes"` are not booleans — they set nothing at all, which is not the same as false.
     */
    fun bool(raw: String?): Boolean? = when (raw) {
        "1", "true" -> true
        "0", "false" -> false
        else -> null
    }

    /**
     * Resolves a directory-valued key to an absolute path, or null meaning "the platform default applies".
     *
     * Absent, blank, and the literal `default` are RetroArch's three spellings of "unset", the last
     * compared case-sensitively (`configuration.c:6918`, `:6825`). An unset key means the platform default
     * directory, never the ROM's own directory — the `runloop.c:8786` content fallback fires only when the
     * effective dir is still empty, which the platform defaults prevent on desktop.
     *
     * A leading `:` is RetroArch's application-directory prefix, expanded by `fill_pathname_expand_special`
     * against the directory of the *running* executable (`file_path.c:1066-1101`). It is the ordinary
     * spelling in Windows-portable configs. emu-atlas detects this and deliberately declines to expand it,
     * because a library handed only a filesystem cannot know which binary will run; we can, because
     * [EmulatorDetector] already resolved it — pass it as [appDir]. Without one we return null and let the
     * caller fall back, rather than treat `:\saves` as a literal relative path.
     *
     * `~` is expanded for the `~` and `~/` spellings only. Upstream's `in_path += 2` runs unconditionally
     * (`file_path.c:1096`), so RetroArch turns `~foo` into `<home>/oo` and reads past the terminator for a
     * bare `~`; that is a bug, not a directory, and we leave such values alone.
     */
    fun directoryValue(raw: String?, home: String, appDir: File? = null): String? {
        if (raw == null || raw.isEmpty() || raw == UNSET) return null
        if (raw.startsWith(APP_DIR_PREFIX)) {
            val relative = raw.drop(1).trimStart('/', '\\')
            val root = appDir ?: return null
            return if (relative.isEmpty()) root.path else File(root, relative).path
        }
        if (raw == "~") return home
        if (raw.startsWith("~/")) return home + raw.substring(1)
        return raw
    }

    private const val UNSET = "default"
    private const val APP_DIR_PREFIX = ":"
}
