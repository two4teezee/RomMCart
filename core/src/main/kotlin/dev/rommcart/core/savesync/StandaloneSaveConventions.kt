package dev.rommcart.core.savesync

import dev.rommcart.core.util.AppPaths
import java.io.File

/**
 * Best-effort per-emulator save/state directory conventions for standalone (non-RetroArch)
 * emulators. On macOS these emulators keep their data under ~/Library/Application Support/<App>/
 * (a .app bundle can't hold user data), NOT next to the executable — so the portable
 * "data-beside-exe" assumption only applies to Windows/Linux. These are fallback defaults:
 * [dev.rommcart.core.model.Emulator.savesDir]/[dev.rommcart.core.model.Emulator.statesDir] win when set.
 */
object StandaloneSaveConventions {
    private val home = File(System.getProperty("user.home"))
    private fun macAppSupport(sub: String) = File(home, "Library/Application Support/$sub")

    fun defaultSavesDir(emulatorId: String, installDir: File): File = when {
        AppPaths.isMac -> when (emulatorId) {
            "duckstation" -> macAppSupport("DuckStation/memcards")
            "pcsx2" -> macAppSupport("PCSX2/memcards")
            "ppsspp" -> macAppSupport("PPSSPP/PSP/SAVEDATA")
            "dolphin" -> macAppSupport("Dolphin/GC")
            else -> File(installDir, "saves")
        }
        else -> when (emulatorId) {
            "pcsx2", "duckstation" -> File(installDir, "memcards")
            "ppsspp" -> File(installDir, "memstick/PSP/SAVEDATA")
            "dolphin" -> File(installDir, "User/GC")
            else -> File(installDir, "saves")
        }
    }

    fun defaultStatesDir(emulatorId: String, installDir: File): File = when {
        AppPaths.isMac -> when (emulatorId) {
            "duckstation" -> macAppSupport("DuckStation/savestates")
            "pcsx2" -> macAppSupport("PCSX2/sstates")
            "ppsspp" -> macAppSupport("PPSSPP/PSP/PPSSPP_STATE")
            "dolphin" -> macAppSupport("Dolphin/StateSaves")
            else -> File(installDir, "states")
        }
        else -> when (emulatorId) {
            "pcsx2" -> File(installDir, "sstates")
            "duckstation" -> File(installDir, "savestates")
            "ppsspp" -> File(installDir, "memstick/PSP/PPSSPP_STATE")
            "dolphin" -> File(installDir, "User/StateSaves")
            else -> File(installDir, "states")
        }
    }
}
