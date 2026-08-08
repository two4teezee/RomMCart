package dev.rommcart.core.download

import dev.rommcart.core.db.EmulatorDao
import dev.rommcart.core.model.EmulatorKind
import dev.rommcart.core.prefs.SettingsStore
import java.io.File

/**
 * Puts downloaded BIOS files where the emulator will actually look for them.
 *
 * Downloading a BIOS into our own folder does nothing on its own: RetroArch reads firmware from its
 * `system_directory`, and until this ran, `Emulator.systemDir` was detected, stored and editable in
 * Settings but never read by anything. So a user could download every BIOS a platform needed and still
 * have no game boot.
 *
 * The app's BIOS folder stays the canonical store — files are **copied**, never moved, so several
 * installs can each hold a copy and the store survives an emulator being uninstalled.
 */
class FirmwareInstaller(
    private val emulatorDao: EmulatorDao,
    private val settings: SettingsStore,
) {

    data class Result(val copied: Int, val skipped: Int, val failed: List<String> = emptyList())

    /**
     * Mirrors every file in the BIOS store into each RetroArch install's system directory.
     *
     * Idempotent: a destination whose existing copy already verifies against the vendored identity table
     * is left alone, so re-running after every download is cheap. Where the table knows nothing about a
     * file — the common case for platform-specific BIOS RomM serves but libretro does not publish — fall
     * back to comparing size, which still avoids rewriting an identical file on every download.
     */
    fun syncToEmulatorSystemDirs(): Result {
        val store = File(settings.current.effectiveBiosDir)
        if (!store.isDirectory) return Result(0, 0)
        val sources = store.listFiles()?.filter { it.isFile }.orEmpty()
        if (sources.isEmpty()) return Result(0, 0)

        val targets = emulatorDao.getAll()
            .filter { it.kind == EmulatorKind.RETROARCH }
            .mapNotNull { it.systemDir }
            .map(::File)
            .distinctBy { it.absolutePath }
        if (targets.isEmpty()) return Result(0, 0)

        var copied = 0
        var skipped = 0
        val failed = mutableListOf<String>()

        for (dir in targets) {
            for (source in sources) {
                val dest = File(dir, source.name)
                if (isAlreadyInstalled(source, dest)) {
                    skipped++
                    continue
                }
                val outcome = runCatching {
                    dir.mkdirs()
                    source.copyTo(dest, overwrite = true)
                }
                if (outcome.isSuccess) copied++ else failed += "${dest.path}: ${outcome.exceptionOrNull()?.message}"
            }
        }
        return Result(copied, skipped, failed)
    }

    private fun isAlreadyInstalled(source: File, dest: File): Boolean {
        if (!dest.isFile) return false
        return when (FirmwareVerifier.check(dest)) {
            FirmwareVerifier.Verdict.VERIFIED -> true
            // A published identity says this copy is wrong — replace it, that is the whole point.
            FirmwareVerifier.Verdict.MISMATCH -> false
            // Nothing published, or nothing comparable: same size is the best evidence available, and it
            // is enough to stop us rewriting an identical file on every single download.
            else -> dest.length() == source.length()
        }
    }
}
