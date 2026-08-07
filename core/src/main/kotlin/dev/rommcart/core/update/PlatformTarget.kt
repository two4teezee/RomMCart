package dev.rommcart.core.update

import dev.rommcart.core.util.AppPaths
import java.io.File

/**
 * Resolves which release asset belongs to the machine we're running on, and where this app is
 * installed — the two facts the in-app updater needs before it can offer to install anything.
 *
 * Asset naming is a contract with `.github/workflows/release.yml`, which publishes installers as
 * `RomMCart-<version>-<os>-<arch>.<ext>` (e.g. `RomMCart-0.1-beta.2-macos-arm64.dmg`).
 */
object PlatformTarget {

    /**
     * The asset filename suffix for the given JVM `os.name` / `os.arch` pair, or null when the
     * combination isn't one we publish for. Pure so it can be tested across platforms.
     */
    fun assetSuffixFor(osName: String, osArch: String): String? {
        val arch = when (osArch.lowercase()) {
            "aarch64", "arm64" -> "arm64"
            "amd64", "x86_64", "x64" -> "x64"
            else -> return null
        }
        val os = osName.lowercase()
        return when {
            os.contains("win") -> "-windows-$arch.msi"
            os.contains("mac") || os.contains("darwin") -> "-macos-$arch.dmg"
            os.contains("linux") -> "-linux-$arch.deb"
            else -> null
        }
    }

    /** The asset suffix for this machine, or null if we don't publish a build for it. */
    val current: String? by lazy {
        assetSuffixFor(System.getProperty("os.name").orEmpty(), System.getProperty("os.arch").orEmpty())
    }

    /**
     * The installed launcher executable, from the `jpackage.app-path` system property jpackage sets
     * on every packaged launch. Null when running from Gradle (`./gradlew :desktop:run`) — which is
     * exactly the signal that there's no installation here to replace.
     */
    val installedAppPath: File? by lazy {
        System.getProperty("jpackage.app-path")?.takeUnless { it.isBlank() }?.let(::File)?.takeIf { it.exists() }
    }

    /**
     * The enclosing `.app` bundle on macOS, walking up from the launcher inside it
     * (`/Applications/RomMCart.app/Contents/MacOS/RomMCart` -> `/Applications/RomMCart.app`).
     */
    val macAppBundle: File? by lazy {
        if (!AppPaths.isMac) null
        else generateSequence(installedAppPath) { it.parentFile }.firstOrNull { it.name.endsWith(".app") }
    }

    /**
     * Whether this build can install an update in place. Linux is excluded deliberately: the `.deb`
     * needs root, and there's no unprivileged path that works across distributions — those users keep
     * the browser download.
     */
    val supportsInAppInstall: Boolean
        get() = when {
            installedAppPath == null -> false
            AppPaths.isWindows -> true
            AppPaths.isMac -> macAppBundle != null
            else -> false
        }
}
