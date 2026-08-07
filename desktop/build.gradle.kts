import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
}

kotlin {
    jvmToolchain(21)
}

// Bundle the platform icon assets (kept next to the UI code) as classpath resources so they load at
// runtime — e.g. "/platforms/snes.svg".
sourceSets["main"].resources.srcDir("src/main/kotlin/dev/rommcart/desktop/ui/assets")

// Bake the human-readable release version + repo slug into a classpath resource so the running app can
// show its own version (About tab) and know where to check for updates. CI passes the full release
// version (e.g. "0.1-beta.1") via -PappVersion; local builds fall back to "dev". This is distinct from
// -PpackageVersion, which is the numeric MAJOR.MINOR.PATCH jpackage demands and drops the -beta suffix.
val appVersion = (project.findProperty("appVersion") as String?) ?: "dev"
val updateRepo = "two4teezee/RomMCart"
val buildInfoDir = layout.buildDirectory.dir("generated/build-info")

val generateBuildInfo by tasks.registering {
    val outDir = buildInfoDir
    val version = appVersion
    val repo = updateRepo
    inputs.property("version", version)
    inputs.property("repo", repo)
    outputs.dir(outDir)
    doLast {
        val file = outDir.get().file("build-info.properties").asFile
        file.parentFile.mkdirs()
        file.writeText("version=$version\nrepo=$repo\n")
    }
}

sourceSets["main"].resources.srcDir(buildInfoDir)
tasks.named("processResources") { dependsOn(generateBuildInfo) }

dependencies {
    implementation(project(":core"))

    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(compose.components.resources)

    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.koin.core)
    implementation(libs.zxing.core)
    implementation(libs.jamepad)

    testImplementation(kotlin("test"))
}

compose.desktop {
    application {
        mainClass = "dev.rommcart.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "RomMCart"
            // jpackage requires a numeric MAJOR.MINOR.PATCH with MAJOR > 0, and Windows additionally
            // requires it to strictly increase between releases or the MSI won't perform a major
            // upgrade (which would break in-app updates). CI passes 1.0.<run_number> via
            // -PpackageVersion for exactly that reason — see .github/workflows/release.yml. This is
            // NOT the version users see; that's -PappVersion, baked in via generateBuildInfo above.
            packageVersion = (project.findProperty("packageVersion") as String?) ?: "1.0.0"
            description = "A desktop client for RomM: sync, download, and launch your game library."
            vendor = "RomMCart"
            licenseFile.set(rootProject.file("LICENSE"))

            windows {
                menuGroup = "RomMCart"
                dirChooser = true
                shortcut = true
                upgradeUuid = "9b2b3c58-6bfa-4a97-9d5e-1f2ce1a1c0de"
                iconFile.set(project.file("packaging/RomMCart.ico"))
            }
            macOS {
                bundleID = "dev.rommcart.desktop"
                iconFile.set(project.file("packaging/RomMCart.icns"))
            }
            linux {
                shortcut = true
                iconFile.set(project.file("packaging/RomMCart.png"))
            }

            modules("java.sql", "java.naming", "jdk.unsupported")
        }

        buildTypes.release.proguard {
            isEnabled.set(false)
        }
    }
}

/**
 * Deletes RomMCart's user data so you can test from a clean slate.
 * Usage:
 *   ./gradlew resetData            # DB + settings + image cache (keeps downloaded ROMs)
 *   ./gradlew resetData -Pall      # also delete downloaded ROMs/BIOS
 */
tasks.register("resetData") {
    group = "rommcart"
    description = "Delete RomMCart user data (DB, settings, cache; add -Pall to also remove downloads)."
    doLast {
        val home = System.getProperty("user.home")
        val os = System.getProperty("os.name").lowercase()
        val dirs = mutableListOf<File>()
        when {
            os.contains("win") -> {
                System.getenv("APPDATA")?.let { dirs += File(it, "RomMCart") }
                System.getenv("LOCALAPPDATA")?.let { dirs += File(it, "RomMCart") }
                if (project.hasProperty("all")) dirs += File(home, "RomMCart")
            }
            os.contains("mac") -> {
                dirs += File(home, "Library/Application Support/RomMCart")
                dirs += File(home, "Library/Caches/RomMCart")
                if (project.hasProperty("all")) dirs += File(home, "RomMCart")
            }
            else -> {
                dirs += File(System.getenv("XDG_DATA_HOME") ?: "$home/.local/share", "rommcart")
                dirs += File(System.getenv("XDG_CACHE_HOME") ?: "$home/.cache", "rommcart")
                if (project.hasProperty("all")) dirs += File(home, "RomMCart")
            }
        }
        dirs.forEach { dir ->
            if (dir.exists()) {
                dir.deleteRecursively()
                logger.lifecycle("Deleted ${dir.absolutePath}")
            } else {
                logger.lifecycle("Not present ${dir.absolutePath}")
            }
        }
        logger.lifecycle("RomMCart data reset complete.")
    }
}
