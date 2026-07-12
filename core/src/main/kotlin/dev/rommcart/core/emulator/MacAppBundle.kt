package dev.rommcart.core.emulator

import java.io.File

/**
 * Helpers for macOS .app bundles. Unlike a Windows .exe or a Linux binary, a .app bundle is a
 * directory, not a directly-executable file — `File.isFile` is false for it, and ProcessBuilder
 * can't exec the bundle path itself. The real Mach-O binary lives inside Contents/MacOS/.
 */
object MacAppBundle {
    fun isBundle(path: String): Boolean {
        val f = File(path)
        return f.isDirectory && f.name.endsWith(".app", ignoreCase = true)
    }

    /** Resolves the actual binary inside Contents/MacOS/ — bundles have exactly one in virtually all cases. */
    fun resolveExecutable(bundlePath: String): String? {
        val macOsDir = File(bundlePath, "Contents/MacOS")
        val files = macOsDir.listFiles { f -> f.isFile } ?: return null
        return files.firstOrNull()?.absolutePath
    }

    /** True for a regular executable file, or a .app bundle whose internal binary we can resolve. */
    fun isValidExecutable(path: String): Boolean {
        val f = File(path)
        if (f.isFile) return true
        return isBundle(path) && resolveExecutable(path) != null
    }

    /**
     * RetroArch.app on macOS does NOT store cores inside the bundle (it's often read-only/notarized) —
     * user-downloaded cores land in ~/Library/Application Support/RetroArch/cores, confirmed against a
     * real local install. Saves/states/BIOS default to ~/Documents/RetroArch/{saves,states,system}.
     */
    fun retroArchSupportDir(): File = File(File(System.getProperty("user.home"), "Library/Application Support"), "RetroArch")

    fun retroArchDocumentsDir(): File = File(File(System.getProperty("user.home"), "Documents"), "RetroArch")
}
