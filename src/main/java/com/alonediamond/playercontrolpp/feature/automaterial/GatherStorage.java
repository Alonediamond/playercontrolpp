package com.alonediamond.playercontrolpp.feature.automaterial;

import com.alonediamond.playercontrolpp.config.Configs.BaritoneSettings;
import com.alonediamond.playercontrolpp.feature.automaterial.container.MarkedStorageTrip;
import com.alonediamond.playercontrolpp.feature.automaterial.container.MarkedStorageTrip.Purpose;
import com.alonediamond.playercontrolpp.feature.automaterial.shulker.ShulkerBoxAccess;
import net.minecraft.core.BlockPos;

/** 一批材料的补盒、装盒和交付。只返回交接结果，清单下标和主状态由备货器推进。 */
final class GatherStorage {
    enum Result { WAIT, NEXT_ITEM, RECHECK_TARGET, RETURN_BOX, INVENTORY_FULL, NO_SPACE, INTERRUPTED }

    private static final int SYNC_TICKS = 15; // 关盒后留给物品栏更新的完整 tick 数
    private static final int NOT_SYNCING = -1;

    private final GatherContext ctx;
    private final ShulkerBoxAccess boxes;
    private final MarkedStorageTrip trip = new MarkedStorageTrip();
    private boolean finalPackingChecked;
    private boolean deliveryChecked;
    private boolean tracePackingRequested;
    private boolean resumeNextItem;
    private int storableBeforePacking = -1;
    private int syncTicksRemaining = NOT_SYNCING;

    GatherStorage(GatherContext ctx, ShulkerBoxAccess boxes) {
        this.ctx = ctx;
        this.boxes = boxes;
    }

    void reset() {
        trip.reset();
        finalPackingChecked = false;
        deliveryChecked = false;
        tracePackingRequested = false;
        resumeNextItem = false;
        storableBeforePacking = -1;
        syncTicksRemaining = NOT_SYNCING;
    }

    boolean tripActive() {
        return trip.isActive();
    }

    BlockPos target() {
        return trip.target();
    }

    String debugStatus() {
        if (tripActive()) return trip.debugStatus();
        if (tracePackingRequested) return "GatherStorage=TRACE_PACKING";
        return "GatherStorage=SYNC remainingTicks=" + syncTicksRemaining;
    }

    /** 每批只在读入清单时补一次空盒。补给返回后直接尝试装盒。 */
    boolean beginBatch() {
        return trip.start(ctx, Purpose.SUPPLY) || packInitialStock();
    }

    private boolean packInitialStock() {
        if (!ShulkerBoxAccess.isEnabled() || !boxes.hasStorableMaterials(ctx)) return false;
        boxes.startStorage(ctx, true);
        return true;
    }

    /** 每次回到清单末尾继续上一阶段，避免目的箱满时反复出发。 */
    boolean finishBatch() {
        if (!finalPackingChecked) {
            finalPackingChecked = true;
            boolean packBeforeDelivery = BaritoneSettings.FETCH_EMPTY_BOXES.getBooleanValue()
                    || BaritoneSettings.AUTO_DELIVER.getBooleanValue();
            if (packBeforeDelivery && boxes.canPack(ctx)) {
                resumeNextItem = true;
                boxes.startStorage(ctx, true);
                return true;
            }
        }
        if (deliveryChecked) return false;
        deliveryChecked = true;
        return trip.start(ctx, Purpose.FINISH);
    }

    boolean makeRoom(boolean atNextItem) {
        if (atNextItem) resumeNextItem = true;
        if (BaritoneSettings.AUTO_DELIVER.getBooleanValue() && !boxes.canPack(ctx)
                && trip.start(ctx, Purpose.MAKE_ROOM)) return true;
        if (!ShulkerBoxAccess.isEnabled() || !boxes.hasStorableMaterials(ctx)) return false;
        ctx.clearMixedBoxReturn();
        ctx.mixedBoxReturnClosing = false;
        storableBeforePacking = boxes.countStorableMaterials(ctx);
        boxes.startStorage(ctx, false);
        return true;
    }

    void requestTracePacking(boolean skipCurrent) {
        if (!ShulkerBoxAccess.isEnabled() || !boxes.hasStorableMaterials(ctx)) return;
        tracePackingRequested = true;
        // 追溯放弃时下标已经推进，整理后不能再重判旧目标。
        resumeNextItem = skipCurrent;
    }

    boolean tracePackingRequested() {
        return tracePackingRequested;
    }

    void packAfterTrace() {
        tracePackingRequested = false;
        boxes.startStorage(ctx, true);
    }

    Result tickTrip() {
        MarkedStorageTrip.Result result = trip.tick(ctx);
        if (result == MarkedStorageTrip.Result.ACTIVE) return Result.WAIT;
        Purpose purpose = trip.purpose();
        trip.reset();
        if (result == MarkedStorageTrip.Result.INTERRUPTED) return Result.INTERRUPTED;
        if (result == MarkedStorageTrip.Result.NO_SPACE) return Result.NO_SPACE;
        return switch (purpose) {
            case MAKE_ROOM -> resume();
            case SUPPLY -> packInitialStock() ? Result.WAIT : Result.NEXT_ITEM;
            case FINISH -> Result.NEXT_ITEM;
        };
    }

    void awaitInventorySync() {
        syncTicksRemaining = SYNC_TICKS;
    }

    boolean syncing() {
        return syncTicksRemaining != NOT_SYNCING;
    }

    Result tickSync() {
        if (syncTicksRemaining > 0) {
            syncTicksRemaining--;
            return Result.WAIT;
        }
        syncTicksRemaining = NOT_SYNCING;
        if (storableBeforePacking >= 0) {
            int before = storableBeforePacking;
            storableBeforePacking = -1;
            // 只有满包整理必须取得实际进展，否则改去交付或停机，不能无限重开同一盒。
            if (boxes.countStorableMaterials(ctx) >= before) {
                return trip.start(ctx, Purpose.MAKE_ROOM) ? Result.WAIT : Result.INVENTORY_FULL;
            }
        }
        if (ctx.mixedBoxReturnSlot >= 0) return Result.RETURN_BOX;
        return resume();
    }

    Result resume() {
        Result next = resumeNextItem ? Result.NEXT_ITEM : Result.RECHECK_TARGET;
        resumeNextItem = false;
        return next;
    }
}
