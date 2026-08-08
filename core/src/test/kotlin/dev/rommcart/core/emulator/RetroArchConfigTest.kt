package dev.rommcart.core.emulator

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The cases that separate RetroArch's real grammar from "split on the first `=`". Each one is a way a
 * naive reader would confidently produce a path the emulator never writes to.
 */
class RetroArchConfigTest {

    private fun values(text: String) = RetroArchConfig.parseText(text).values

    // --- the grammar -----------------------------------------------------------------------------

    @Test
    fun readsQuotedAndUnquotedValues() {
        val v = values(
            """
            savefile_directory = "/mnt/saves"
            savestate_directory = /mnt/states
            """.trimIndent(),
        )
        assertEquals("/mnt/saves", v["savefile_directory"])
        assertEquals("/mnt/states", v["savestate_directory"])
    }

    @Test
    fun dropsLineWhenKeyIsTightAgainstEquals() {
        // '=' is itself a graph character, so the key run swallows it and no '=' follows: RetroArch
        // drops the entry and the setting keeps its default. Reading "/x" here would attest a
        // directory this install never saves to.
        val parsed = RetroArchConfig.parseText("""savefile_directory="/x"""")
        assertNull(parsed["savefile_directory"])
        assertEquals(listOf("savefile_directory"), parsed.dropped.map { it.key })
    }

    @Test
    fun firstOccurrenceOfDuplicateKeyWins() {
        val v = values(
            """
            savefile_directory = "/first"
            savefile_directory = "/second"
            """.trimIndent(),
        )
        assertEquals("/first", v["savefile_directory"])
    }

    @Test
    fun unquotedValueEndsAtFirstSpace() {
        // config_file_extract_value takes the graph run, so an unquoted path with a space truncates.
        assertEquals("/mnt/my", values("savefile_directory = /mnt/my saves")["savefile_directory"])
        assertEquals("/mnt/my saves", values("""savefile_directory = "/mnt/my saves"""")["savefile_directory"])
    }

    @Test
    fun similarlyNamedKeysDoNotCollide() {
        // The old prefix-matching reader answered savefiles_in_content_dir for savefile_directory.
        val v = values(
            """
            savefiles_in_content_dir = "true"
            savefile_directory = "/mnt/saves"
            """.trimIndent(),
        )
        assertEquals("true", v["savefiles_in_content_dir"])
        assertEquals("/mnt/saves", v["savefile_directory"])
    }

    @Test
    fun stripsCommentsButNotHashesInsideQuotedValues() {
        val v = values(
            """
            # a whole-line comment
            savefile_directory = "/mnt/saves" # trailing comment
            system_directory = "/mnt/c#sharp"
            """.trimIndent(),
        )
        assertEquals("/mnt/saves", v["savefile_directory"])
        assertEquals("/mnt/c#sharp", v["system_directory"])
    }

    @Test
    fun stopsAtFirstNulByte() {
        // A cfg NUL-padded by an unclean shutdown sets only what stands before the padding.
        val v = values("savefile_directory = \"/mnt/saves\"\n\u0000sort_savefiles_enable = \"true\"")
        assertEquals("/mnt/saves", v["savefile_directory"])
        assertNull(v["sort_savefiles_enable"])
    }

    @Test
    fun missingClosingQuoteTakesRestOfLine() {
        assertEquals("/mnt/saves", values("""savefile_directory = "/mnt/saves""")["savefile_directory"])
    }

    // --- booleans --------------------------------------------------------------------------------

    @Test
    fun booleanVocabularyIsExactAndCaseSensitive() {
        assertEquals(true, RetroArchConfig.bool("true"))
        assertEquals(true, RetroArchConfig.bool("1"))
        assertEquals(false, RetroArchConfig.bool("false"))
        assertEquals(false, RetroArchConfig.bool("0"))
        // Outside the vocabulary the setting keeps its previous value — "not a boolean" is not "false".
        assertNull(RetroArchConfig.bool("TRUE"))
        assertNull(RetroArchConfig.bool("yes"))
        assertNull(RetroArchConfig.bool(null))
    }

    // --- directory values ------------------------------------------------------------------------

    @Test
    fun unsetSpellingsAllMeanPlatformDefault() {
        val home = "/home/u"
        assertNull(RetroArchConfig.directoryValue(null, home))
        assertNull(RetroArchConfig.directoryValue("", home))
        assertNull(RetroArchConfig.directoryValue("default", home))
        // Case-sensitive: "Default" is a real relative path, not the unset spelling.
        assertEquals("Default", RetroArchConfig.directoryValue("Default", home))
    }

    @Test
    fun expandsAppDirectoryPrefixAgainstTheExecutable() {
        // ":\saves" is the stock spelling in a Windows-portable install. emu-atlas declines to expand
        // it because it cannot know which binary runs; we resolved it during detection.
        val appDir = File("/opt/RetroArch")
        assertEquals(
            File("/opt/RetroArch/saves").path,
            RetroArchConfig.directoryValue(":\\saves", "/home/u", appDir),
        )
        assertEquals(
            File("/opt/RetroArch/saves").path,
            RetroArchConfig.directoryValue(":/saves", "/home/u", appDir),
        )
        assertEquals("/opt/RetroArch", RetroArchConfig.directoryValue(":", "/home/u", appDir))
    }

    @Test
    fun appRelativeValueWithoutAnExecutableIsUnresolvedNotLiteral() {
        // Falling back beats treating ":\saves" as a relative path and creating a folder called ":".
        assertNull(RetroArchConfig.directoryValue(":\\saves", "/home/u", appDir = null))
    }

    @Test
    fun expandsTildeOnlyInTheSpellingsRetroArchGetsRight() {
        val home = "/home/u"
        assertEquals(home, RetroArchConfig.directoryValue("~", home))
        assertEquals("/home/u/saves", RetroArchConfig.directoryValue("~/saves", home))
        // Upstream turns "~foo" into "<home>/oo" via an unconditional in_path += 2. That is a bug, not
        // a directory — leave the value alone rather than reproduce it.
        assertEquals("~foo", RetroArchConfig.directoryValue("~foo", home))
    }

    // --- file access -----------------------------------------------------------------------------

    @Test
    fun unreadableFileParsesToNullSoCallersCanFallBack() {
        assertNull(RetroArchConfig.parse(File("/nonexistent/retroarch.cfg")))
    }

    @Test
    fun parsesARealisticConfigFile() {
        val f = File.createTempFile("retroarch", ".cfg").apply { deleteOnExit() }
        f.writeText(
            """
            # RetroArch config
            savefile_directory = ":\saves"
            sort_savefiles_enable = "true"
            sort_savefiles_by_content_enable = "false"
            savefiles_in_content_dir = "false"
            """.trimIndent(),
        )
        val parsed = assertNotNull(RetroArchConfig.parse(f))
        assertEquals("true", parsed["sort_savefiles_enable"])
        assertEquals(":\\saves", parsed["savefile_directory"])
    }
}
