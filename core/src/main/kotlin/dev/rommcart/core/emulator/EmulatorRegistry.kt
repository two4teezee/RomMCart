package dev.rommcart.core.emulator

/** Static knowledge about known emulators and platform/core mappings. */
object EmulatorRegistry {

    data class KnownEmulator(
        val id: String,
        val name: String,
        val isRetroArch: Boolean,
        /** Candidate executable names (Windows-first; matched case-insensitively). */
        val executables: List<String>,
        /** Relative folders under a typical install root to probe. */
        val windowsInstallDirs: List<String> = emptyList(),
        /** Command template; {rom} and {core} are substituted. */
        val argsTemplate: String = "\"{rom}\"",
        /** Platform slugs this standalone emulator handles. */
        val platforms: List<String> = emptyList(),
    )

    val KNOWN: List<KnownEmulator> = listOf(
        KnownEmulator(
            id = "retroarch",
            name = "RetroArch",
            isRetroArch = true,
            executables = listOf("retroarch.exe", "retroarch"),
            windowsInstallDirs = listOf("RetroArch-Win64", "RetroArch"),
            argsTemplate = "-L \"{core}\" \"{rom}\"",
        ),
        KnownEmulator(
            id = "dolphin",
            name = "Dolphin",
            isRetroArch = false,
            executables = listOf("Dolphin.exe", "dolphin-emu"),
            windowsInstallDirs = listOf("Dolphin-x64", "Dolphin"),
            argsTemplate = "-b -e \"{rom}\"",
            platforms = listOf("gc", "ngc", "gamecube", "wii"),
        ),
        KnownEmulator(
            id = "pcsx2",
            name = "PCSX2",
            isRetroArch = false,
            executables = listOf("pcsx2-qt.exe", "pcsx2.exe", "PCSX2.exe"),
            windowsInstallDirs = listOf("PCSX2"),
            argsTemplate = "-batch \"{rom}\"",
            platforms = listOf("ps2", "playstation-2"),
        ),
        KnownEmulator(
            id = "duckstation",
            name = "DuckStation",
            isRetroArch = false,
            executables = listOf("duckstation-qt-x64-ReleaseLTCG.exe", "duckstation-qt.exe", "duckstation.exe"),
            windowsInstallDirs = listOf("DuckStation"),
            argsTemplate = "-batch \"{rom}\"",
            platforms = listOf("psx", "ps1", "playstation"),
        ),
        KnownEmulator(
            id = "ppsspp",
            name = "PPSSPP",
            isRetroArch = false,
            executables = listOf("PPSSPPWindows64.exe", "PPSSPPWindows.exe", "PPSSPPSDL"),
            windowsInstallDirs = listOf("PPSSPP"),
            argsTemplate = "\"{rom}\"",
            platforms = listOf("psp"),
        ),
        KnownEmulator(
            id = "rpcs3",
            name = "RPCS3",
            isRetroArch = false,
            executables = listOf("rpcs3.exe", "rpcs3"),
            windowsInstallDirs = listOf("RPCS3"),
            argsTemplate = "\"{rom}\"",
            platforms = listOf("ps3", "playstation-3"),
        ),
        KnownEmulator(
            id = "ryujinx",
            name = "Ryujinx",
            isRetroArch = false,
            executables = listOf("Ryujinx.exe", "Ryujinx.Ava.exe", "Ryujinx"),
            windowsInstallDirs = listOf("Ryujinx", "publish"),
            argsTemplate = "\"{rom}\"",
            platforms = listOf("switch", "nintendo-switch"),
        ),
        KnownEmulator(
            id = "melonds",
            name = "melonDS",
            isRetroArch = false,
            executables = listOf("melonDS.exe", "melonDS"),
            windowsInstallDirs = listOf("melonDS"),
            argsTemplate = "\"{rom}\"",
            platforms = listOf("nds", "ds", "nintendo-ds"),
        ),
        KnownEmulator(
            id = "mgba",
            name = "mGBA",
            isRetroArch = false,
            executables = listOf("mGBA.exe", "mgba-qt", "mgba"),
            windowsInstallDirs = listOf("mGBA"),
            argsTemplate = "\"{rom}\"",
            platforms = listOf("gba", "gb", "gbc"),
        ),
        KnownEmulator(
            id = "flycast",
            name = "Flycast",
            isRetroArch = false,
            executables = listOf("flycast.exe", "flycast"),
            windowsInstallDirs = listOf("Flycast"),
            argsTemplate = "\"{rom}\"",
            platforms = listOf("dreamcast", "dc", "naomi", "atomiswave"),
        ),
        KnownEmulator(
            id = "cemu",
            name = "Cemu",
            isRetroArch = false,
            executables = listOf("Cemu.exe", "cemu"),
            windowsInstallDirs = listOf("Cemu"),
            argsTemplate = "-g \"{rom}\"",
            platforms = listOf("wiiu", "wii-u"),
        ),
        KnownEmulator(
            id = "xemu",
            name = "xemu",
            isRetroArch = false,
            executables = listOf("xemu.exe", "xemu"),
            windowsInstallDirs = listOf("xemu"),
            argsTemplate = "-dvd_path \"{rom}\"",
            platforms = listOf("xbox"),
        ),
        KnownEmulator(
            id = "ares",
            name = "ares",
            isRetroArch = false,
            executables = listOf("ares.exe", "ares"),
            windowsInstallDirs = listOf("ares"),
            argsTemplate = "\"{rom}\"",
            platforms = listOf("snes", "nes", "n64", "md", "genesis", "sms", "gg"),
        ),
    )

    fun byId(id: String): KnownEmulator? = KNOWN.firstOrNull { it.id == id }

    /**
     * Default RetroArch core (libretro) per RomM platform slug. Used as the
     * suggested core when RetroArch is the chosen emulator.
     */
    val DEFAULT_CORES: Map<String, String> = mapOf(
        "nes" to "nestopia",
        "snes" to "snes9x",
        "n64" to "mupen64plus_next",
        "gb" to "gambatte",
        "gbc" to "gambatte",
        "gba" to "mgba",
        "nds" to "melonds",
        "ds" to "melonds",
        "genesis" to "genesis_plus_gx",
        "md" to "genesis_plus_gx",
        "megadrive" to "genesis_plus_gx",
        "sms" to "genesis_plus_gx",
        "gg" to "genesis_plus_gx",
        "saturn" to "mednafen_saturn",
        "psx" to "swanstation",
        "ps1" to "swanstation",
        "playstation" to "swanstation",
        "psp" to "ppsspp",
        "dreamcast" to "flycast",
        "dc" to "flycast",
        "pcengine" to "mednafen_pce",
        "tg16" to "mednafen_pce",
        "neogeo" to "fbneo",
        "arcade" to "fbneo",
        "mame" to "mame",
        "atari2600" to "stella",
        "atari7800" to "prosystem",
        "lynx" to "handy",
        "wonderswan" to "mednafen_wswan",
        "ngp" to "mednafen_ngp",
        "3do" to "opera",
        "colecovision" to "bluemsx",
        "msx" to "bluemsx",
        "c64" to "vice_x64",
        "amiga" to "puae",
    )

    fun defaultCore(platformSlug: String): String? {
        val slug = platformSlug.lowercase()
        DEFAULT_CORES[slug]?.let { return it }
        return DEFAULT_CORES.entries.firstOrNull { slug.contains(it.key) }?.value
    }

    /** Standalone emulator best matching a platform slug. */
    fun standaloneFor(platformSlug: String): KnownEmulator? {
        val slug = platformSlug.lowercase()
        return KNOWN.filter { !it.isRetroArch }.firstOrNull { emu -> emu.platforms.any { slug.contains(it) } }
    }

    /**
     * Best-guess emulator for a platform when nothing's explicitly assigned — prefers an installed
     * standalone emulator known to handle this platform, then falls back to any installed RetroArch
     * (a universal multi-system emulator). Deliberately does NOT fall back to "just pick whatever's
     * first installed": that would have no relation to the platform being played, and both game
     * launching ([dev.rommcart.core.emulator.GameLauncher]) and save/state resolution
     * ([dev.rommcart.core.savesync.SaveSyncEngine]) need to agree on the same guess — otherwise a
     * save could get looked for in a different emulator's folder than the one that actually plays it.
     */
    fun autoSelect(platformSlug: String, installed: List<dev.rommcart.core.model.Emulator>): dev.rommcart.core.model.Emulator? {
        standaloneFor(platformSlug)?.let { known -> installed.firstOrNull { it.id == known.id }?.let { return it } }
        return installed.firstOrNull { it.kind == dev.rommcart.core.model.EmulatorKind.RETROARCH }
    }
}
