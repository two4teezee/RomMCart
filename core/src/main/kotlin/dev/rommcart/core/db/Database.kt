package dev.rommcart.core.db

import dev.rommcart.core.util.AppPaths
import java.io.File
import java.sql.Connection
import java.sql.DriverManager

/**
 * Lightweight SQLite-backed persistence. Uses a single shared connection guarded
 * by a lock (SQLite serializes writes anyway). Schema is created/migrated on open.
 */
class Database private constructor(private val conn: Connection) {

    private val lock = Any()

    fun <T> read(block: (Connection) -> T): T = synchronized(lock) { block(conn) }
    fun <T> write(block: (Connection) -> T): T = synchronized(lock) { block(conn) }

    fun close() = synchronized(lock) { conn.close() }

    /**
     * Rewrites an absolute-path prefix in [column] of [table] from [oldPrefix] to
     * [newPrefix] (exact prefix match, no LIKE wildcards). [table]/[column] are
     * caller-controlled constants, never user input.
     */
    fun remapPathPrefix(table: String, column: String, oldPrefix: String, newPrefix: String): Int = write { c ->
        c.prepareStatement(
            "UPDATE $table SET $column = ? || substr($column, ?) " +
                "WHERE $column IS NOT NULL AND substr($column, 1, ?) = ?",
        ).use { ps ->
            ps.setString(1, newPrefix)
            ps.setInt(2, oldPrefix.length + 1)
            ps.setInt(3, oldPrefix.length)
            ps.setString(4, oldPrefix)
            ps.executeUpdate()
        }
    }

    companion object {
        const val SCHEMA_VERSION = 1

        fun open(file: File = AppPaths.databaseFile): Database {
            Class.forName("org.sqlite.JDBC")
            file.parentFile?.mkdirs()
            val conn = DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}")
            conn.createStatement().use { st ->
                st.execute("PRAGMA journal_mode=WAL")
                st.execute("PRAGMA foreign_keys=ON")
                st.execute("PRAGMA synchronous=NORMAL")
            }
            val db = Database(conn)
            db.migrate()
            return db
        }

        /** In-memory database for tests. */
        fun openInMemory(): Database {
            Class.forName("org.sqlite.JDBC")
            val conn = DriverManager.getConnection("jdbc:sqlite::memory:")
            val db = Database(conn)
            db.migrate()
            return db
        }
    }

    private fun migrate() = write { c ->
        c.createStatement().use { st ->
            st.executeUpdate("CREATE TABLE IF NOT EXISTS schema_meta (version INTEGER NOT NULL)")
            SCHEMA.forEach { st.executeUpdate(it) }
            // Lightweight additive migrations for pre-existing databases.
            MIGRATIONS.forEach { runCatching { st.executeUpdate(it) } }
            val rs = st.executeQuery("SELECT version FROM schema_meta LIMIT 1")
            if (!rs.next()) {
                st.executeUpdate("INSERT INTO schema_meta(version) VALUES ($SCHEMA_VERSION)")
            }
        }
    }
}

private val SCHEMA = listOf(
    """
    CREATE TABLE IF NOT EXISTS platforms (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        rommId INTEGER NOT NULL UNIQUE,
        slug TEXT NOT NULL,
        fsSlug TEXT NOT NULL,
        name TEXT NOT NULL,
        displayName TEXT NOT NULL,
        romCount INTEGER NOT NULL DEFAULT 0,
        logoPath TEXT,
        urlLogo TEXT,
        customRomPath TEXT,
        customSavesPath TEXT,
        customStatesPath TEXT,
        preferredExtension TEXT,
        syncEnabled INTEGER NOT NULL DEFAULT 1
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS games (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        rommId INTEGER UNIQUE,
        platformId INTEGER NOT NULL,
        platformSlug TEXT NOT NULL,
        title TEXT NOT NULL,
        sortTitle TEXT NOT NULL,
        searchTitle TEXT NOT NULL,
        fileName TEXT NOT NULL DEFAULT '',
        fsExtension TEXT,
        localPath TEXT,
        m3uPath TEXT,
        isMultiDisc INTEGER NOT NULL DEFAULT 0,
        fileSizeBytes INTEGER,
        summary TEXT,
        releaseYear INTEGER,
        genres TEXT,
        franchises TEXT,
        companies TEXT,
        collections TEXT,
        gameModes TEXT,
        regions TEXT,
        languages TEXT,
        players TEXT,
        rating REAL,
        youtubeVideoId TEXT,
        igdbId INTEGER,
        raId INTEGER,
        hasheousId INTEGER,
        coverPath TEXT,
        urlCover TEXT,
        backgroundPath TEXT,
        gradientColors TEXT,
        screenshotUrls TEXT,
        urlTitleScreen TEXT,
        titleScreenPath TEXT,
        screenshotPath TEXT,
        manualUrl TEXT,
        userRating INTEGER NOT NULL DEFAULT 0,
        userDifficulty INTEGER NOT NULL DEFAULT 0,
        completion INTEGER NOT NULL DEFAULT 0,
        status TEXT,
        backlogged INTEGER NOT NULL DEFAULT 0,
        nowPlaying INTEGER NOT NULL DEFAULT 0,
        isFavorite INTEGER NOT NULL DEFAULT 0,
        isHidden INTEGER NOT NULL DEFAULT 0,
        playCount INTEGER NOT NULL DEFAULT 0,
        playTimeMinutes INTEGER NOT NULL DEFAULT 0,
        lastPlayed INTEGER,
        addedAt INTEGER NOT NULL,
        achievementCount INTEGER NOT NULL DEFAULT 0,
        earnedAchievementCount INTEGER NOT NULL DEFAULT 0,
        achievementsFetchedAt INTEGER,
        customSavesPath TEXT,
        FOREIGN KEY(platformId) REFERENCES platforms(id) ON DELETE CASCADE
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_games_platform ON games(platformId)",
    "CREATE INDEX IF NOT EXISTS idx_games_search ON games(searchTitle)",
    "CREATE INDEX IF NOT EXISTS idx_games_lastPlayed ON games(lastPlayed)",
    """
    CREATE TABLE IF NOT EXISTS game_files (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        gameId INTEGER NOT NULL,
        rommFileId INTEGER NOT NULL,
        fileName TEXT NOT NULL,
        category TEXT,
        fileSizeBytes INTEGER NOT NULL DEFAULT 0,
        localPath TEXT,
        discIndex INTEGER,
        FOREIGN KEY(gameId) REFERENCES games(id) ON DELETE CASCADE
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_gamefiles_game ON game_files(gameId)",
    """
    CREATE TABLE IF NOT EXISTS collections (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        rommId INTEGER,
        name TEXT NOT NULL,
        description TEXT,
        type TEXT NOT NULL,
        isFavorite INTEGER NOT NULL DEFAULT 0,
        coverPath TEXT,
        isPinned INTEGER NOT NULL DEFAULT 0,
        pinOrder INTEGER NOT NULL DEFAULT 0,
        addedAt INTEGER NOT NULL DEFAULT 0,
        isHidden INTEGER NOT NULL DEFAULT 0
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS collection_games (
        collectionId INTEGER NOT NULL,
        gameId INTEGER NOT NULL,
        PRIMARY KEY(collectionId, gameId),
        FOREIGN KEY(collectionId) REFERENCES collections(id) ON DELETE CASCADE,
        FOREIGN KEY(gameId) REFERENCES games(id) ON DELETE CASCADE
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS firmware (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        rommId INTEGER NOT NULL UNIQUE,
        platformId INTEGER NOT NULL,
        fileName TEXT NOT NULL,
        fileSizeBytes INTEGER NOT NULL DEFAULT 0,
        md5Hash TEXT,
        localPath TEXT,
        isVerified INTEGER NOT NULL DEFAULT 0,
        FOREIGN KEY(platformId) REFERENCES platforms(id) ON DELETE CASCADE
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS downloads (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        gameId INTEGER,
        rommId INTEGER NOT NULL,
        rommFileId INTEGER,
        platformSlug TEXT NOT NULL,
        title TEXT NOT NULL,
        fileName TEXT NOT NULL,
        kind TEXT NOT NULL,
        totalBytes INTEGER NOT NULL DEFAULT 0,
        downloadedBytes INTEGER NOT NULL DEFAULT 0,
        status TEXT NOT NULL,
        error TEXT,
        queuedAt INTEGER NOT NULL
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS achievements (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        gameId INTEGER NOT NULL,
        raAchievementId INTEGER NOT NULL,
        title TEXT NOT NULL,
        description TEXT,
        points INTEGER NOT NULL DEFAULT 0,
        badgePath TEXT,
        badgeUrl TEXT,
        earned INTEGER NOT NULL DEFAULT 0,
        earnedHardcore INTEGER NOT NULL DEFAULT 0,
        earnedDate TEXT,
        displayOrder INTEGER NOT NULL DEFAULT 0,
        type TEXT,
        FOREIGN KEY(gameId) REFERENCES games(id) ON DELETE CASCADE
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_ach_game ON achievements(gameId)",
    """
    CREATE TABLE IF NOT EXISTS emulator_configs (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        platformId INTEGER NOT NULL,
        gameId INTEGER,
        emulatorId TEXT NOT NULL,
        coreId TEXT,
        customArgs TEXT
    )
    """,
    "CREATE UNIQUE INDEX IF NOT EXISTS idx_emuconf_platform ON emulator_configs(platformId, IFNULL(gameId, -1))",
    """
    CREATE TABLE IF NOT EXISTS emulators (
        id TEXT PRIMARY KEY,
        name TEXT NOT NULL,
        executablePath TEXT NOT NULL,
        kind TEXT NOT NULL,
        coresDir TEXT,
        savesDir TEXT,
        statesDir TEXT,
        systemDir TEXT,
        manuallyAdded INTEGER NOT NULL DEFAULT 0,
        dirsUserEdited INTEGER NOT NULL DEFAULT 0,
        sortOrder INTEGER NOT NULL DEFAULT 0
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS play_sessions (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        gameId INTEGER NOT NULL,
        rommId INTEGER,
        startTime INTEGER NOT NULL,
        endTime INTEGER NOT NULL,
        durationMs INTEGER NOT NULL,
        uploaded INTEGER NOT NULL DEFAULT 0
    )
    """,
    """
    CREATE TABLE IF NOT EXISTS save_sync (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        gameId INTEGER NOT NULL,
        rommId INTEGER NOT NULL,
        emulator TEXT,
        fileName TEXT NOT NULL,
        kind TEXT NOT NULL DEFAULT 'SAVE',
        slot INTEGER,
        localPath TEXT,
        localHash TEXT,
        localModified INTEGER NOT NULL DEFAULT 0,
        serverSaveId INTEGER,
        serverHash TEXT,
        serverUpdatedAt TEXT,
        lastUploadedHash TEXT,
        status TEXT NOT NULL DEFAULT 'UNKNOWN',
        serverFileName TEXT
    )
    """,
    "CREATE INDEX IF NOT EXISTS idx_savesync_game ON save_sync(gameId)",
)

/** Additive migrations applied to existing databases; failures (e.g. duplicate column) are ignored. */
private val MIGRATIONS = listOf(
    "ALTER TABLE emulators ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0",
    // Defaults to 0 on every pre-existing row, which is deliberate: those rows hold directories written
    // by an older detection that never read retroarch.cfg, so the next scan should correct them. A user
    // who hand-edited an auto-detected emulator before this column existed loses that edit once — the
    // old schema kept no record distinguishing it from detection's own output.
    "ALTER TABLE emulators ADD COLUMN dirsUserEdited INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE games ADD COLUMN collections TEXT",
    "ALTER TABLE games ADD COLUMN manualUrl TEXT",
    "ALTER TABLE collections ADD COLUMN addedAt INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE collections ADD COLUMN isHidden INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE save_sync ADD COLUMN kind TEXT NOT NULL DEFAULT 'SAVE'",
    "ALTER TABLE save_sync ADD COLUMN serverFileName TEXT",
    "ALTER TABLE games ADD COLUMN hasheousId INTEGER",
    "ALTER TABLE firmware ADD COLUMN isVerified INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE achievements ADD COLUMN type TEXT",
    "ALTER TABLE platforms ADD COLUMN customSavesPath TEXT",
    "ALTER TABLE platforms ADD COLUMN customStatesPath TEXT",
    "ALTER TABLE platforms ADD COLUMN preferredExtension TEXT",
    "ALTER TABLE games ADD COLUMN customSavesPath TEXT",
    "ALTER TABLE games ADD COLUMN urlTitleScreen TEXT",
    "ALTER TABLE games ADD COLUMN titleScreenPath TEXT",
    "ALTER TABLE games ADD COLUMN screenshotPath TEXT",
    // Our old hashes were SHA-1 (40 hex chars); the server uses MD5 (32). Null the stale SHA-1
    // values so comparisons don't perpetually mismatch. Length-guarded so these are idempotent
    // (the MIGRATIONS list re-runs every launch) and can never touch a real MD5 value.
    "UPDATE save_sync SET localHash = NULL WHERE length(localHash) = 40",
    "UPDATE save_sync SET lastUploadedHash = NULL WHERE length(lastUploadedHash) = 40",
)
