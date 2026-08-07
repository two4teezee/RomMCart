package dev.rommcart.desktop.app

import dev.rommcart.desktop.input.InputDispatcher
import dev.rommcart.desktop.input.ModalityTracker
import kotlinx.coroutines.CoroutineScope
import org.koin.core.qualifier.named
import org.koin.dsl.module

val desktopModule = module {
    single { ModalityTracker() }
    single { InputDispatcher() }
    single<dev.rommcart.core.cache.ImageReencoder> { dev.rommcart.desktop.theme.SkiaImageReencoder() }

    // Registered here rather than in coreModule so they can be given BuildInfo.repo — the generated
    // build-info.properties lives in :desktop, and this keeps the repo slug in one place.
    single { dev.rommcart.core.update.UpdateChecker(BuildInfo.repo) }
    single { dev.rommcart.core.update.UpdateInstaller(get()) }

    single {
        AppState(
            settings = get(),
            connection = get(),
            platformDao = get(),
            gameDao = get(),
            collectionDao = get(),
            firmwareDao = get(),
            emulatorDao = get(),
            emulatorConfigDao = get(),
            database = get(),
            librarySync = get(),
            downloadManager = get(),
            imageCache = get(),
            mediaStore = get(),
            activityLog = get(),
            emulatorDetector = get(),
            gameLauncher = get(),
            playSessionTracker = get(),
            saveSyncEngine = get(),
            saveWatcher = get(),
            achievementService = get(),
            backgroundScheduler = get(),
            storageManager = get(),
            updateChecker = get(),
            updateInstaller = get(),
            thisDayInGaming = get(),
            scope = get<CoroutineScope>(named("appScope")),
        )
    }
}
