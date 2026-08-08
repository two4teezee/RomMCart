package dev.rommcart.core.di

import dev.rommcart.core.achievement.AchievementService
import dev.rommcart.core.api.RomMConnection
import dev.rommcart.core.cache.ImageCache
import dev.rommcart.core.cache.MediaStore
import dev.rommcart.core.db.AchievementDao
import dev.rommcart.core.db.CollectionDao
import dev.rommcart.core.db.Database
import dev.rommcart.core.db.DownloadDao
import dev.rommcart.core.db.EmulatorConfigDao
import dev.rommcart.core.db.EmulatorDao
import dev.rommcart.core.db.FirmwareDao
import dev.rommcart.core.db.GameDao
import dev.rommcart.core.db.GameFileDao
import dev.rommcart.core.db.PlatformDao
import dev.rommcart.core.db.PlaySessionDao
import dev.rommcart.core.db.SaveSyncDao
import dev.rommcart.core.activity.ActivityLog
import dev.rommcart.core.download.DownloadManager
import dev.rommcart.core.download.FirmwareInstaller
import dev.rommcart.core.emulator.EmulatorDetector
import dev.rommcart.core.emulator.GameLauncher
import dev.rommcart.core.emulator.PlaySessionTracker
import dev.rommcart.core.prefs.SettingsStore
import dev.rommcart.core.savesync.SaveSyncEngine
import dev.rommcart.core.savesync.SaveWatcher
import dev.rommcart.core.storage.StorageManager
import dev.rommcart.core.sync.BackgroundScheduler
import dev.rommcart.core.sync.LibrarySync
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
    single { dev.rommcart.core.gaming.ThisDayInGamingService() }
    // UpdateChecker/UpdateInstaller are registered in desktopModule instead — they need BuildInfo's
    // repo slug, which only :desktop generates.

    // Services
    single { ActivityLog(get(named("appScope"))) }
    single { ImageCache(get(), get(), get(), get(), get(), get(), get(named("appScope"))) }
    single { MediaStore(get(), get()) }
    single { LibrarySync(get(), get(), get(), get(), get(), get(), get()) }
    single { FirmwareInstaller(get(), get()) }
    single { DownloadManager(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(named("appScope"))) }
    single { EmulatorDetector(get()) }
    single { GameLauncher(get(), get(), get(), get(), get()) }
    single { PlaySessionTracker(get(), get(), get(), get(), get(named("appScope"))) }
    single { AchievementService(get(), get(), get(), get()) }
    single { SaveSyncEngine(get(), get(), get(), get(), get(), get(), get(), get()) }
    single { SaveWatcher(get(), get(named("appScope"))) }
    single { BackgroundScheduler(get(), get(), get(), get(named("appScope"))) }
    single { StorageManager(get(), get()) }
}
