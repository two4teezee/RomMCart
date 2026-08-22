package dev.rommcart.core.storage

import dev.rommcart.core.db.Database
import dev.rommcart.core.prefs.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The three user-relocatable storage roots. */
enum class StorageDir { ROMS, BIOS, IMAGES }

/**
 * Manages the ROM / BIOS / image-cache directories: reports current locations,
 * whether they contain anything, and relocates them. When the user opts to move
 * contents, files are moved and all absolute paths stored in the DB are remapped
 * (games, discs, firmware, cover/background art, badges, platform logos).
 */
class StorageManager(
    private val db: Database,
    private val settings: SettingsStore,
) {
    fun currentDir(kind: StorageDir): String = when (kind) {
        StorageDir.ROMS -> settings.current.effectiveRomsDir
        StorageDir.BIOS -> settings.current.effectiveBiosDir
        StorageDir.IMAGES -> settings.current.effectiveImageCacheDir
    }

    /** True if the current directory exists and has at least one entry. */
    fun hasContents(kind: StorageDir): Boolean {
        val dir = File(currentDir(kind))
        return dir.isDirectory && (dir.listFiles()?.isNotEmpty() ?: false)
    }

    /**
     * Changes [kind]'s directory to [newPath]. If [moveContents] is true and the
     * old directory has contents, files are moved and DB paths are remapped.
     */
    suspend fun changeDirectory(kind: StorageDir, newPath: String, moveContents: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val oldDir = File(currentDir(kind)).absoluteFile
                val newDir = File(newPath).absoluteFile
                if (oldDir.absolutePath == newDir.absolutePath) {
                    persist(kind, newDir.absolutePath)
                    return@runCatching
                }
                newDir.mkdirs()

                val nested = newDir.absolutePath.startsWith(oldDir.absolutePath + File.separator) ||
                    oldDir.absolutePath.startsWith(newDir.absolutePath + File.separator)

                if (moveContents && oldDir.isDirectory && !nested) {
                    oldDir.listFiles()?.forEach { child ->
                        val dest = File(newDir, child.name)
                        child.copyRecursively(dest, overwrite = false)
                    }
                    remap(kind, oldDir.absolutePath, newDir.absolutePath)
                    oldDir.listFiles()?.forEach { it.deleteRecursively() }
                }

                persist(kind, newDir.absolutePath)
            }
        }

    private fun persist(kind: StorageDir, path: String) = settings.update {
        when (kind) {
            StorageDir.ROMS -> it.copy(romsDir = path)
            StorageDir.BIOS -> it.copy(biosDir = path)
            StorageDir.IMAGES -> it.copy(imageCacheDir = path)
        }
    }

    private fun remap(kind: StorageDir, old: String, new: String) {
        when (kind) {
            StorageDir.ROMS -> {
                db.remapPathPrefix("games", "localPath", old, new)
                db.remapPathPrefix("games", "m3uPath", old, new)
                db.remapPathPrefix("game_files", "localPath", old, new)
            }
            StorageDir.BIOS -> {
                db.remapPathPrefix("firmware", "localPath", old, new)
            }
            StorageDir.IMAGES -> {
                db.remapPathPrefix("games", "coverPath", old, new)
                db.remapPathPrefix("games", "backgroundPath", old, new)
                db.remapPathPrefix("games", "titleScreenPath", old, new)
                db.remapPathPrefix("games", "screenshotPath", old, new)
                db.remapPathPrefix("achievements", "badgePath", old, new)
                db.remapPathPrefix("platforms", "logoPath", old, new)
            }
        }
    }
}
