package dev.rommcart.core.savesync

import dev.rommcart.core.api.RomMSave
import dev.rommcart.core.model.SaveSyncRecord

/** One server-side save in a slot, reduced to what an upload decision needs. */
data class SlotEntry(
    val id: Long,
    val contentHash: String?,
    val sizeBytes: Long,
    val updatedAtMillis: Long?,
)

/**
 * The server's view of one (rom, slot) at decision time.
 *
 * [headIsCurrentForDevice] mirrors RomM's own upload guard, which 409s an `overwrite=false` upload
 * unless the calling device is current on the newest save in the slot. The server reports it per
 * device as `device_syncs[].is_current`, but only when the saves were fetched with a `device_id` —
 * hence the tri-state: null means "we could not ask", never "no".
 */
data class SlotView(
    /** Newest save in the slot; null when the slot is empty. */
    val head: SlotEntry?,
    /** Every other save in the slot — drives dedupe prediction and repair. */
    val others: List<SlotEntry> = emptyList(),
    /** Whether THIS device is current on [head]; null when unknowable (no device id, no device_syncs). */
    val headIsCurrentForDevice: Boolean? = null,
    /** True when the server synthesized our sync entry, i.e. this device has never synced [head]. */
    val headNeverSyncedByDevice: Boolean = false,
)

/** The local side of the same decision. */
data class LocalView(
    val localHash: String?,
    /** The last hash we know both sides agreed on — [SaveSyncRecord.lastUploadedHash]. */
    val baselineHash: String?,
    val localSizeBytes: Long?,
    val localModifiedMillis: Long,
    val serverSaveId: Long?,
)

/** Why [SaveUploadPolicy.decide] returned what it did — carried into logs and the activity feed. */
enum class DecisionReason {
    NO_LOCAL_BYTES,
    EMPTY_SLOT,
    SERVER_HAS_LOCAL_BYTES,
    LOCAL_UNCHANGED,
    SERVER_ONLY_CHANGE,
    HEAD_IS_OURS,
    DEDUPE_PREDICTED,
    GUARD_BOOKKEEPING,
    NO_BASELINE,
    BOTH_CHANGED,
    SERVER_NEWER_BY_TIME,
    UNKNOWN_HEAD,
}

sealed interface UploadDecision {
    /** Send the bytes. [overwrite] is true only where head-ownership is already established. */
    data class Upload(val overwrite: Boolean, val reason: DecisionReason) : UploadDecision

    /** The server already holds our exact bytes — adopt its row, transfer nothing. */
    data class Adopt(val saveId: Long, val reason: DecisionReason) : UploadDecision

    data class Download(val saveId: Long, val reason: DecisionReason) : UploadDecision

    data class Conflict(val reason: DecisionReason) : UploadDecision

    data class Skip(val reason: DecisionReason) : UploadDecision
}

/**
 * Decides what to do with one local save against its server slot, with no IO of its own.
 *
 * The load-bearing idea is **head-ownership**. RomM's upload guard rejects an `overwrite=false`
 * upload when this device is not current on the slot's newest save, and that rejection is
 * ambiguous on its face: it fires both when our sync bookkeeping is merely stale (harmless) and
 * when another device pushed progress we have never seen (the case that loses data). Missing
 * bookkeeping alone therefore proves nothing. Forcing is safe only when the head is demonstrably
 * *ours* — by the server's own `is_current`, by row identity, or by content matching our baseline.
 *
 * The invariant every caller depends on: [decide] never returns `Upload(overwrite = true)` unless
 * head-ownership holds.
 */
object SaveUploadPolicy {

    /**
     * Builds the slot view from a `GET /api/saves` result. Pass the [deviceId] the saves were
     * fetched with — with none, `device_syncs` comes back empty and the guard is unpredictable.
     *
     * Slot matching is strict, mirroring the server: its guard and its content dedupe both query
     * `Save.slot == slot`, and SQL never matches a NULL slot against a named one. Folding null-slot
     * archival saves in here would make us see a head the guard doesn't, inventing conflicts.
     */
    fun slotViewOf(
        serverSaves: List<RomMSave>,
        slot: String,
        deviceId: String?,
    ): SlotView {
        val inSlot = serverSaves.filter { it.slot == slot }
        val head = inSlot.maxByOrNull { parseIsoMillis(it.updatedAt) ?: 0L } ?: return SlotView(head = null)
        val ourSync = deviceId?.let { id -> head.deviceSyncs.firstOrNull { it.deviceId == id } }
        val headUpdated = parseIsoMillis(head.updatedAt)
        // The server synthesizes a placeholder entry stamped with the save's own updatedAt when this
        // device has no sync row at all. is_current is `last_synced_at >= updated_at`, so equal
        // timestamps with is_current=false can only be that placeholder, never a real stale sync.
        val neverSynced = ourSync != null && !ourSync.isCurrent &&
            headUpdated != null && parseIsoMillis(ourSync.lastSyncedAt) == headUpdated
        return SlotView(
            head = entryOf(head),
            others = inSlot.filterNot { it.id == head.id }.map(::entryOf),
            headIsCurrentForDevice = ourSync?.isCurrent,
            headNeverSyncedByDevice = neverSynced,
        )
    }

    fun localViewOf(record: SaveSyncRecord, localSizeBytes: Long?): LocalView =
        LocalView(
            localHash = record.localHash,
            baselineHash = record.lastUploadedHash,
            localSizeBytes = localSizeBytes,
            localModifiedMillis = record.localModified,
            serverSaveId = record.serverSaveId,
        )

    /**
     * The single upload decision. [trustsServerHash] is the >= 4.9 capability — below it the
     * server's content hashes can't be compared against ours, so every hash-based leg is skipped.
     */
    fun decide(local: LocalView, slot: SlotView, trustsServerHash: Boolean): UploadDecision {
        val localHash = local.localHash ?: return UploadDecision.Skip(DecisionReason.NO_LOCAL_BYTES)
        // Nothing to supersede, so the guard cannot fire.
        val head = slot.head ?: return UploadDecision.Upload(false, DecisionReason.EMPTY_SLOT)

        // The server already has these exact bytes — adopting its row costs no transfer and
        // pre-empts the server-side dedupe that would otherwise hand us back a non-head row.
        if (trustsServerHash && head.contentHash != null && head.contentHash == localHash &&
            sizesAgree(local.localSizeBytes, head.sizeBytes)
        ) {
            return UploadDecision.Adopt(head.id, DecisionReason.SERVER_HAS_LOCAL_BYTES)
        }

        val headIsOurs = slot.headIsCurrentForDevice == true ||
            (local.serverSaveId != null && local.serverSaveId == head.id) ||
            (
                trustsServerHash && head.contentHash != null &&
                    local.baselineHash != null && head.contentHash == local.baselineHash
                )

        if (localHash == local.baselineHash) {
            // Nothing new locally, so any difference on the server is the server's to keep.
            return if (headIsOurs) {
                UploadDecision.Skip(DecisionReason.LOCAL_UNCHANGED)
            } else {
                UploadDecision.Download(head.id, DecisionReason.SERVER_ONLY_CHANGE)
            }
        }

        if (headIsOurs) {
            // Our bytes match an older row in this slot, so an overwrite=false upload would dedupe
            // into that row and leave serverSaveId pointing at a non-head save — which reads as
            // "needs download" on the next pass and starts a flip-flop. We own the head, so forcing
            // supersedes nobody.
            val predictedDedupe = trustsServerHash &&
                slot.others.any { it.contentHash != null && it.contentHash == localHash }
            return if (predictedDedupe) {
                UploadDecision.Upload(true, DecisionReason.DEDUPE_PREDICTED)
            } else {
                UploadDecision.Upload(false, DecisionReason.HEAD_IS_OURS)
            }
        }

        // The head belongs to someone else and we have local changes — never upload from here.
        if (local.baselineHash == null) return UploadDecision.Conflict(DecisionReason.NO_BASELINE)
        if (trustsServerHash && head.contentHash != null) {
            return UploadDecision.Conflict(DecisionReason.BOTH_CHANGED)
        }
        // Pre-4.9 last resort: two unsynchronized clocks. Its outcomes are download or conflict,
        // never overwrite, so skew can cost a needless prompt or fetch but cannot lose data.
        val serverMillis = head.updatedAtMillis ?: return UploadDecision.Conflict(DecisionReason.UNKNOWN_HEAD)
        return if (local.localModifiedMillis <= 0 || serverMillis > local.localModifiedMillis) {
            UploadDecision.Download(head.id, DecisionReason.SERVER_NEWER_BY_TIME)
        } else {
            UploadDecision.Conflict(DecisionReason.UNKNOWN_HEAD)
        }
    }

    /**
     * Re-grades a decision taken *after* the server actually rejected an `overwrite=false` upload.
     * Reaching an [UploadDecision.Upload] verdict on a re-decide that already knows the guard fired
     * means head-ownership was established some other way, so the rejection was stale bookkeeping
     * and forcing is safe. Every other verdict passes through untouched.
     */
    fun afterGuardRejection(decision: UploadDecision): UploadDecision = when (decision) {
        is UploadDecision.Upload -> UploadDecision.Upload(true, DecisionReason.GUARD_BOOKKEEPING)
        else -> decision
    }

    /**
     * True when an `overwrite=false` upload came back as an *older* row in the slot — the server
     * deduped our content instead of making us the head, so the record would point at a non-head save.
     */
    fun dedupeRepairNeeded(returnedSaveId: Long, headBeforeUpload: SlotView): Boolean =
        headBeforeUpload.others.any { it.id == returnedSaveId }

    /** What a local scan should do with a record whose backing file is gone. */
    enum class PruneAction { KEEP, TOMBSTONE, DELETE }

    /**
     * A record with sync history keeps its row when the file disappears: [SaveSyncRecord.lastUploadedHash]
     * is the only baseline three-way resolution has, and dropping it makes the next sync fall back to
     * "local changed, no baseline" — which used to mean an unguarded upload.
     */
    fun pruneAction(record: SaveSyncRecord, fileExists: Boolean): PruneAction = when {
        fileExists -> PruneAction.KEEP
        record.serverSaveId != null || record.lastUploadedHash != null -> PruneAction.TOMBSTONE
        else -> PruneAction.DELETE
    }

    internal fun parseIsoMillis(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return runCatching { java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()
    }

    private fun entryOf(save: RomMSave) =
        SlotEntry(
            id = save.id,
            contentHash = save.contentHash,
            sizeBytes = save.fileSizeBytes,
            updatedAtMillis = parseIsoMillis(save.updatedAt),
        )

    /** A size mismatch disproves a hash match; either side reporting nothing is simply no evidence. */
    private fun sizesAgree(localSize: Long?, headSize: Long): Boolean =
        localSize == null || headSize <= 0L || localSize == headSize
}
