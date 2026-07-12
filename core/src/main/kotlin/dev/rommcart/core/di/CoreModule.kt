package dev.argosy.core.di

import dev.argosy.core.achievement.AchievementService
import dev.argosy.core.api.RomMConnection
import dev.argosy.core.cache.ImageCache
import dev.argosy.core.cache.MediaStore
import dev.argosy.core.db.AchievementDao
import dev.argosy.core.db.CollectionDao
import dev.argosy.core.db.Database
import dev.argosy.core.db.DownloadDao
import dev.argosy.core.db.EmulatorConfigDao
import dev.argosy.core.db.EmulatorDao
import dev.argosy.core.db.FirmwareDao
import dev.argosy.core.db.GameDao
import dev.argosy.core.db.GameFileDao
import dev.argosy.core.db.PlatformDao
import dev.argosy.core.db.PlaySessionDao
import dev.argosy.core.db.SaveSyncDao
import dev.argosy.core.activity.ActivityLog
import dev.argosy.core.download.DownloadManager
import dev.argosy.core.emulator.EmulatorDetector
import dev.argosy.core.emulator.GameLauncher
import dev.argosy.core.emulator.PlaySessionTracker
import dev.argosy.core.prefs.SettingsStore
import dev.argosy.core.savesync.SaveSyncEngine
import dev.argosy.core.savesync.SaveWatcher
import dev.argosy.core.storage.StorageManager
import dev.argosy.core.sync.BackgroundScheduler
import dev.argosy.core.sync.LibrarySync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.plus
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * Koin module for the shared core. The desktop app supplies a top-level
 * [CoroutineScope] via the "appScope" qualifier and adds its own UI module.
 */
val coreModule = module {
    single { SettingsStore() }
    single { Database.open() }

    single(named("appScope")) { CoroutineScope(SupervisorJob()) }

    // DAOs
    single { PlatformDao(get()) }
    single { GameDao(get()) }
    single { GameFileDao(get()) }
    single { CollectionDao(get()) }
    single { FirmwareDao(get()) }
    single { DownloadDao(get()) }
    single { AchievementDao(get()) }
    single { EmulatorDao(get()) }
    single { EmulatorConfigDao(get()) }
    single { PlaySessionDao(get()) }
    single { SaveSyncDao(get()) }

    // Networking
    single { RomMConnection(get()) }

    // Services
    single { ActivityLog(get(named("appScope"))) }
    single { ImageCache(get(), get(), get(), get(), get(), get(), get(named("appScope"))) }
    single { MediaStore(get(), get()) }
    single { LibrarySync(get(), get(), get(), get(), get(), get(), get()) }
    single { DownloadManager(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(named("appScope"))) }
    single { EmulatorDetector(get()) }
    single { GameLauncher(get(), get(), get(), get()) }
    single { PlaySessionTracker(get(), get(), get(), get(), get(named("appScope"))) }
    single { AchievementService(get(), get(), get(), get()) }
    single { SaveSyncEngine(get(), get(), get(), get(), get(), get(), get()) }
    single { SaveWatcher(get(), get(named("appScope"))) }
    single { BackgroundScheduler(get(), get(), get(), get(named("appScope"))) }
    single { StorageManager(get(), get()) }
}
