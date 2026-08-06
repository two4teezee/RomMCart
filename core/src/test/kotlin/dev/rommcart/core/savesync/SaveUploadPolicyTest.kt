package dev.rommcart.core.savesync

import dev.rommcart.core.api.RomMDeviceSync
import dev.rommcart.core.api.RomMSave
import dev.rommcart.core.model.SaveSyncRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SaveUploadPolicyTest {

    private val slot = "autosave"

    private fun save(
        id: Long,
        slotName: String? = "autosave",
        hash: String? = null,
        size: Long = 0,
        updatedAt: String? = "2026-08-04T12:00:00Z",
        syncs: List<RomMDeviceSync> = emptyList(),
    ) = RomMSave(
        id = id,
        slot = slotName,
        contentHash = hash,
        fileSizeBytes = size,
        updatedAt = updatedAt,
        deviceSyncs = syncs,
    )

    private fun entry(id: Long = 1, hash: String? = null, size: Long = 0, updated: Long? = 2_000L) =
        SlotEntry(id = id, contentHash = hash, sizeBytes = size, updatedAtMillis = updated)

    private fun local(
        localHash: String? = "LOCAL",
        baseline: String? = null,
        size: Long? = null,
        modified: Long = 1_000L,
        serverSaveId: Long? = null,
    ) = LocalView(
        localHash = localHash,
        baselineHash = baseline,
        localSizeBytes = size,
        localModifiedMillis = modified,
        serverSaveId = serverSaveId,
    )

    private fun record(serverSaveId: Long? = null, lastUploadedHash: String? = null) =
        SaveSyncRecord(
            gameId = 1,
            rommId = 2,
            emulator = "mgba",
            fileName = "game.srm",
            serverSaveId = serverSaveId,
            lastUploadedHash = lastUploadedHash,
        )

    // -- decide --------------------------------------------------------------

    @Test
    fun emptySlotUploadsWithoutForcing() {
        val d = SaveUploadPolicy.decide(local(), SlotView(head = null), trustsServerHash = true)
        assertEquals(UploadDecision.Upload(false, DecisionReason.EMPTY_SLOT), d)
    }

    @Test
    fun tombstonedRecordNeverUploads() {
        for (view in listOf(SlotView(head = null), SlotView(head = entry(hash = "SERVER")))) {
            val d = SaveUploadPolicy.decide(local(localHash = null), view, trustsServerHash = true)
            assertEquals(UploadDecision.Skip(DecisionReason.NO_LOCAL_BYTES), d)
        }
    }

    @Test
    fun localUnchangedAndHeadOursIsNoOp() {
        val d = SaveUploadPolicy.decide(
            local(localHash = "SAME", baseline = "SAME", serverSaveId = 7),
            SlotView(head = entry(id = 7, hash = "OTHER")),
            trustsServerHash = true,
        )
        assertEquals(UploadDecision.Skip(DecisionReason.LOCAL_UNCHANGED), d)
    }

    @Test
    fun localUnchangedAndHeadForeignDownloads() {
        val d = SaveUploadPolicy.decide(
            local(localHash = "SAME", baseline = "SAME", serverSaveId = 7),
            SlotView(head = entry(id = 99, hash = "THEIRS")),
            trustsServerHash = true,
        )
        assertEquals(UploadDecision.Download(99, DecisionReason.SERVER_ONLY_CHANGE), d)
    }

    @Test
    fun headOwnedByRowIdentityUploadsWithoutForcing() {
        val d = SaveUploadPolicy.decide(
            local(localHash = "NEW", baseline = "OLD", serverSaveId = 7),
            SlotView(head = entry(id = 7, hash = "OLD")),
            trustsServerHash = true,
        )
        assertEquals(UploadDecision.Upload(false, DecisionReason.HEAD_IS_OURS), d)
    }

    @Test
    fun headOwnedByBaselineHashUploadsWithoutForcing() {
        val d = SaveUploadPolicy.decide(
            local(localHash = "NEW", baseline = "OLD", serverSaveId = null),
            SlotView(head = entry(id = 42, hash = "OLD")),
            trustsServerHash = true,
        )
        assertEquals(UploadDecision.Upload(false, DecisionReason.HEAD_IS_OURS), d)
    }

    @Test
    fun headOwnedByServerIsCurrentUploadsWithoutForcing() {
        // Neither row id nor hash identifies the head as ours; only the server's own is_current does.
        val d = SaveUploadPolicy.decide(
            local(localHash = "NEW", baseline = "OLD", serverSaveId = null),
            SlotView(head = entry(id = 42, hash = "UNKNOWN"), headIsCurrentForDevice = true),
            trustsServerHash = true,
        )
        assertEquals(UploadDecision.Upload(false, DecisionReason.HEAD_IS_OURS), d)
    }

    @Test
    fun serverHoldingOurBytesIsAdopted() {
        val d = SaveUploadPolicy.decide(
            local(localHash = "SAME", baseline = "OLD", size = 512),
            SlotView(head = entry(id = 5, hash = "SAME", size = 512)),
            trustsServerHash = true,
        )
        assertEquals(UploadDecision.Adopt(5, DecisionReason.SERVER_HAS_LOCAL_BYTES), d)
    }

    @Test
    fun hashMatchWithSizeMismatchIsNotAdopted() {
        val d = SaveUploadPolicy.decide(
            local(localHash = "SAME", baseline = null, size = 512),
            SlotView(head = entry(id = 5, hash = "SAME", size = 4096)),
            trustsServerHash = true,
        )
        assertEquals(UploadDecision.Conflict(DecisionReason.NO_BASELINE), d)
    }

    @Test
    fun hashesUntrustedNeverAdopts() {
        val d = SaveUploadPolicy.decide(
            local(localHash = "SAME", baseline = "SAME", size = 512, serverSaveId = 5),
            SlotView(head = entry(id = 5, hash = "SAME", size = 512)),
            trustsServerHash = false,
        )
        assertEquals(UploadDecision.Skip(DecisionReason.LOCAL_UNCHANGED), d)
    }

    @Test
    fun bothSidesChangedIsAConflict() {
        val d = SaveUploadPolicy.decide(
            local(localHash = "MINE", baseline = "BASE", serverSaveId = 7),
            SlotView(head = entry(id = 99, hash = "THEIRS")),
            trustsServerHash = true,
        )
        assertEquals(UploadDecision.Conflict(DecisionReason.BOTH_CHANGED), d)
    }

    @Test
    fun foreignHeadWithNoBaselineConflictsRatherThanUploading() {
        val d = SaveUploadPolicy.decide(
            local(localHash = "MINE", baseline = null),
            SlotView(head = entry(id = 99, hash = "THEIRS")),
            trustsServerHash = true,
        )
        assertEquals(UploadDecision.Conflict(DecisionReason.NO_BASELINE), d)
        assertFalse(d is UploadDecision.Upload)
    }

    @Test
    fun legacyServerNewerByTimeDownloads() {
        val d = SaveUploadPolicy.decide(
            local(localHash = "MINE", baseline = "BASE", modified = 1_000L),
            SlotView(head = entry(id = 99, hash = "THEIRS", updated = 9_000L)),
            trustsServerHash = false,
        )
        assertEquals(UploadDecision.Download(99, DecisionReason.SERVER_NEWER_BY_TIME), d)
    }

    @Test
    fun legacyLocalNewerConflictsRatherThanUploading() {
        val d = SaveUploadPolicy.decide(
            local(localHash = "MINE", baseline = "BASE", modified = 9_000L),
            SlotView(head = entry(id = 99, hash = "THEIRS", updated = 1_000L)),
            trustsServerHash = false,
        )
        assertEquals(UploadDecision.Conflict(DecisionReason.UNKNOWN_HEAD), d)
        assertFalse(d is UploadDecision.Upload)
    }

    @Test
    fun legacyUntimedForeignHeadConflicts() {
        val d = SaveUploadPolicy.decide(
            local(localHash = "MINE", baseline = "BASE"),
            SlotView(head = entry(id = 99, hash = "THEIRS", updated = null)),
            trustsServerHash = false,
        )
        assertEquals(UploadDecision.Conflict(DecisionReason.UNKNOWN_HEAD), d)
    }

    @Test
    fun ourBytesMatchingAnOlderSlotRowForcesToAvoidDedupe() {
        val d = SaveUploadPolicy.decide(
            local(localHash = "REVERTED", baseline = "OLD", serverSaveId = 7),
            SlotView(head = entry(id = 7, hash = "OLD"), others = listOf(entry(id = 3, hash = "REVERTED"))),
            trustsServerHash = true,
        )
        assertEquals(UploadDecision.Upload(true, DecisionReason.DEDUPE_PREDICTED), d)
    }

    @Test
    fun forcedUploadIsOnlyEverReturnedWhenTheHeadIsOurs() {
        val heads = listOf(
            "ours-by-id" to entry(id = 7, hash = "HEAD"),
            "foreign" to entry(id = 99, hash = "HEAD"),
        )
        val baselines = listOf(null, "HEAD", "OTHER")
        val currents = listOf(null, true, false)
        var forced = 0
        for ((label, head) in heads) {
            for (baseline in baselines) {
                for (trusts in listOf(true, false)) {
                    for (isCurrent in currents) {
                        for (others in listOf(emptyList(), listOf(entry(id = 3, hash = "LOCAL")))) {
                            val l = local(localHash = "LOCAL", baseline = baseline, serverSaveId = 7)
                            val view = SlotView(head, others, headIsCurrentForDevice = isCurrent)
                            val d = SaveUploadPolicy.decide(l, view, trusts)
                            if (d is UploadDecision.Upload && d.overwrite) {
                                forced++
                                val headIsOurs = isCurrent == true ||
                                    l.serverSaveId == head.id ||
                                    (trusts && head.contentHash == baseline)
                                assertTrue(
                                    headIsOurs,
                                    "forced overwrite on a head we do not own ($label, baseline=$baseline, " +
                                        "trusts=$trusts, isCurrent=$isCurrent)",
                                )
                            }
                        }
                    }
                }
            }
        }
        assertTrue(forced > 0, "sweep never exercised a forced upload")
    }

    // -- slotViewOf ----------------------------------------------------------

    @Test
    fun newestSaveInSlotBecomesTheHead() {
        val saves = listOf(
            save(id = 1, updatedAt = "2026-08-01T00:00:00Z"),
            save(id = 2, updatedAt = "2026-08-04T00:00:00Z"),
            save(id = 3, updatedAt = "2026-08-02T00:00:00Z"),
        )
        val view = SaveUploadPolicy.slotViewOf(saves, slot, deviceId = null)
        assertEquals(2, view.head?.id)
        assertEquals(setOf(1L, 3L), view.others.map { it.id }.toSet())
    }

    @Test
    fun otherSlotsAndNullSlotArchivalSavesAreExcluded() {
        // The server's guard queries `Save.slot == slot`, and SQL never matches a NULL slot against
        // a named one — so a null-slot archival save must not be seen as this slot's head.
        val saves = listOf(
            save(id = 1, slotName = null, updatedAt = "2026-08-06T00:00:00Z"),
            save(id = 2, slotName = "manual", updatedAt = "2026-08-05T00:00:00Z"),
            save(id = 3, updatedAt = "2026-08-01T00:00:00Z"),
        )
        val view = SaveUploadPolicy.slotViewOf(saves, slot, deviceId = null)
        assertEquals(3, view.head?.id)
        assertTrue(view.others.isEmpty())
    }

    @Test
    fun aSlotHoldingOnlyArchivalSavesReadsAsEmpty() {
        val saves = listOf(save(id = 1, slotName = null), save(id = 2, slotName = "manual"))
        assertNull(SaveUploadPolicy.slotViewOf(saves, slot, "dev-a").head)
    }

    @Test
    fun emptySlotYieldsNoHead() {
        val view = SaveUploadPolicy.slotViewOf(listOf(save(id = 1, slotName = "manual")), slot, "dev-a")
        assertNull(view.head)
    }

    @Test
    fun currencyIsUnknownWithoutADeviceIdOrSyncEntries() {
        val withSyncs = listOf(save(id = 1, syncs = listOf(RomMDeviceSync(deviceId = "dev-a", isCurrent = true))))
        assertNull(SaveUploadPolicy.slotViewOf(withSyncs, slot, deviceId = null).headIsCurrentForDevice)
        assertNull(SaveUploadPolicy.slotViewOf(listOf(save(id = 1)), slot, "dev-a").headIsCurrentForDevice)
    }

    @Test
    fun anotherDevicesSyncEntryLeavesCurrencyUnknown() {
        val saves = listOf(save(id = 1, syncs = listOf(RomMDeviceSync(deviceId = "dev-b", isCurrent = true))))
        assertNull(SaveUploadPolicy.slotViewOf(saves, slot, "dev-a").headIsCurrentForDevice)
    }

    @Test
    fun ourSyncEntryDrivesCurrency() {
        val current = listOf(
            save(
                id = 1,
                updatedAt = "2026-08-04T12:00:00Z",
                syncs = listOf(RomMDeviceSync(deviceId = "dev-a", lastSyncedAt = "2026-08-04T12:00:00Z", isCurrent = true)),
            ),
        )
        assertEquals(true, SaveUploadPolicy.slotViewOf(current, slot, "dev-a").headIsCurrentForDevice)

        val stale = listOf(
            save(
                id = 1,
                updatedAt = "2026-08-04T12:00:00Z",
                syncs = listOf(RomMDeviceSync(deviceId = "dev-a", lastSyncedAt = "2026-08-01T00:00:00Z", isCurrent = false)),
            ),
        )
        val staleView = SaveUploadPolicy.slotViewOf(stale, slot, "dev-a")
        assertEquals(false, staleView.headIsCurrentForDevice)
        assertFalse(staleView.headNeverSyncedByDevice)
    }

    @Test
    fun synthesizedPlaceholderIsRecognizedAsNeverSynced() {
        // The server stamps the placeholder with the save's own updatedAt, so equal timestamps
        // alongside is_current=false can only mean "this device has no sync row for the head".
        val saves = listOf(
            save(
                id = 1,
                updatedAt = "2026-08-04T12:00:00Z",
                syncs = listOf(RomMDeviceSync(deviceId = "dev-a", lastSyncedAt = "2026-08-04T12:00:00Z", isCurrent = false)),
            ),
        )
        val view = SaveUploadPolicy.slotViewOf(saves, slot, "dev-a")
        assertTrue(view.headNeverSyncedByDevice)
        assertEquals(false, view.headIsCurrentForDevice)
    }

    @Test
    fun malformedTimestampsDoNotThrow() {
        val saves = listOf(save(id = 1, updatedAt = "not-a-date"), save(id = 2, updatedAt = null))
        val view = SaveUploadPolicy.slotViewOf(saves, slot, deviceId = null)
        assertNull(view.head?.updatedAtMillis)
    }

    // -- afterGuardRejection / dedupeRepairNeeded / pruneAction ---------------

    @Test
    fun guardRejectionUpgradesOnlyUploadVerdicts() {
        assertEquals(
            UploadDecision.Upload(true, DecisionReason.GUARD_BOOKKEEPING),
            SaveUploadPolicy.afterGuardRejection(UploadDecision.Upload(false, DecisionReason.HEAD_IS_OURS)),
        )
        for (d in listOf(
            UploadDecision.Download(1, DecisionReason.SERVER_ONLY_CHANGE),
            UploadDecision.Conflict(DecisionReason.BOTH_CHANGED),
            UploadDecision.Adopt(1, DecisionReason.SERVER_HAS_LOCAL_BYTES),
            UploadDecision.Skip(DecisionReason.LOCAL_UNCHANGED),
        )) {
            assertEquals(d, SaveUploadPolicy.afterGuardRejection(d))
        }
    }

    @Test
    fun dedupeRepairIsNeededOnlyWhenAnOlderRowComesBack() {
        val view = SlotView(head = entry(id = 10), others = listOf(entry(id = 3), entry(id = 4)))
        assertTrue(SaveUploadPolicy.dedupeRepairNeeded(3, view))
        assertFalse(SaveUploadPolicy.dedupeRepairNeeded(10, view))
        assertFalse(SaveUploadPolicy.dedupeRepairNeeded(77, view))
        assertFalse(SaveUploadPolicy.dedupeRepairNeeded(3, SlotView(head = null)))
    }

    @Test
    fun onlyRecordsWithoutSyncHistoryArePruned() {
        assertEquals(
            SaveUploadPolicy.PruneAction.KEEP,
            SaveUploadPolicy.pruneAction(record(), fileExists = true),
        )
        assertEquals(
            SaveUploadPolicy.PruneAction.DELETE,
            SaveUploadPolicy.pruneAction(record(), fileExists = false),
        )
        assertEquals(
            SaveUploadPolicy.PruneAction.TOMBSTONE,
            SaveUploadPolicy.pruneAction(record(lastUploadedHash = "BASE"), fileExists = false),
        )
        assertEquals(
            SaveUploadPolicy.PruneAction.TOMBSTONE,
            SaveUploadPolicy.pruneAction(record(serverSaveId = 5), fileExists = false),
        )
    }
}
