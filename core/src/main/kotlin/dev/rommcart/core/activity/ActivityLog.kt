package dev.rommcart.core.activity

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** High-level kind of a logged operation, used for filtering on the Downloads screen. */
enum class ActivityCategory { MEDIA, SAVE }

enum class ActivityStatus { RUNNING, SUCCESS, FAILED }

/** Whether a logged operation sent data up to the server or pulled it down. */
enum class ActivityDirection { UPLOAD, DOWNLOAD }

data class ActivityEntry(
    val id: Long,
    val category: ActivityCategory,
    val title: String,
    val subtitle: String,
    val status: ActivityStatus,
    val error: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    /** Re-run action for a failed entry (used by the Downloads screen's Retry). */
    val retry: (suspend () -> Unit)? = null,
    /** Upload vs download — surfaced as a direction badge and the "Uploads" filter on the Downloads screen. */
    val direction: ActivityDirection = ActivityDirection.DOWNLOAD,
)

/**
 * Session-scoped log of media downloads and save/state sync operations. Shown on the Downloads screen
 * alongside the persistent download queue, so every download/sync type is visible in one place.
 * Bounded to the most recent [MAX] entries.
 */
class ActivityLog(private val scope: CoroutineScope) {
    private val _entries = MutableStateFlow<List<ActivityEntry>>(emptyList())
    val entries: StateFlow<List<ActivityEntry>> = _entries.asStateFlow()

    @Synchronized private fun nextId(): Long = ++counter
    private var counter = 0L

    @Synchronized
    private fun add(entry: ActivityEntry) { _entries.value = (_entries.value + entry).takeLast(MAX) }

    @Synchronized
    private fun update(id: Long, transform: (ActivityEntry) -> ActivityEntry) {
        _entries.value = _entries.value.map { if (it.id == id) transform(it) else it }
    }

    private fun succeed(id: Long) = update(id) { it.copy(status = ActivityStatus.SUCCESS, updatedAt = System.currentTimeMillis()) }
    private fun failed(id: Long, error: String?) = update(id) { it.copy(status = ActivityStatus.FAILED, error = error, updatedAt = System.currentTimeMillis()) }

    /**
     * Records a RUNNING entry, runs [block], then marks it SUCCESS or FAILED. [retry] re-runs the op
     * from the Downloads screen. Rethrows so callers' own error handling is unchanged.
     */
    suspend fun <T> track(
        category: ActivityCategory,
        title: String,
        subtitle: String,
        retry: (suspend () -> Unit)? = null,
        direction: ActivityDirection = ActivityDirection.DOWNLOAD,
        block: suspend () -> T,
    ): T {
        val id = nextId()
        add(ActivityEntry(id, category, title, subtitle, ActivityStatus.RUNNING, retry = retry, direction = direction))
        return try {
            block().also { succeed(id) }
        } catch (t: Throwable) {
            failed(id, t.message)
            throw t
        }
    }

    /** Records a completed (or already-known) entry directly, without wrapping a block. */
    @Synchronized
    fun log(
        category: ActivityCategory,
        title: String,
        subtitle: String,
        status: ActivityStatus,
        error: String? = null,
        retry: (suspend () -> Unit)? = null,
        direction: ActivityDirection = ActivityDirection.DOWNLOAD,
    ) {
        add(ActivityEntry(nextId(), category, title, subtitle, status, error, retry = retry, direction = direction))
    }

    /** Drops finished (success/failed) entries, keeping anything still running. */
    @Synchronized
    fun clearFinished() { _entries.value = _entries.value.filter { it.status == ActivityStatus.RUNNING } }

    /**
     * Re-runs every failed entry that carries a retry action. Each retry re-invokes the original
     * operation, which logs its own fresh entry — so the stale failed one is removed first.
     */
    fun retryFailed() {
        val toRetry = _entries.value.filter { it.status == ActivityStatus.FAILED && it.retry != null }
        if (toRetry.isEmpty()) return
        _entries.value = _entries.value - toRetry.toSet()
        toRetry.forEach { entry -> scope.launch(Dispatchers.IO) { runCatching { entry.retry!!.invoke() } } }
    }

    companion object { private const val MAX = 200 }
}
