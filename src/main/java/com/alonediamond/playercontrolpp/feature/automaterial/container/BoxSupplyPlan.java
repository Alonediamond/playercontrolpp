package com.alonediamond.playercontrolpp.feature.automaterial.container;

import com.alonediamond.playercontrolpp.feature.automaterial.GatherContext;
import com.alonediamond.playercontrolpp.feature.automaterial.material.MaterialItemEntry;
import com.alonediamond.playercontrolpp.integration.QuickShulkerIntegration;
import com.alonediamond.playercontrolpp.util.ItemUtil;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** 按堆叠上限估算需要的盒内槽数。只拿本趟能使用的空盒，留下散装、退料和回收空间。 */
public final class BoxSupplyPlan {
    private static final int BOX_SLOTS = 27;
    private static final int RESERVED_SLOTS = 6;

    private BoxSupplyPlan() {}

    public static int boxesNeeded(long requiredSlots, long availableSlots, int freeInventorySlots) {
        long missing = Math.max(0, requiredSlots - availableSlots);
        int limit = Math.max(0, Math.min(freeInventorySlots - RESERVED_SLOTS, freeInventorySlots / 2));
        return (int) Math.min(limit, Math.ceilDiv(missing, BOX_SLOTS));
    }

    public static int estimate(GatherContext ctx, boolean delivering) {
        long slots = 0;
        for (MaterialItemEntry entry : ctx.requirements.entries()) {
            if (!entry.item.canFitInsideContainerItems()) continue;
            int gap = Math.max(0, entry.neededCount - ctx.countAccounted(entry.item));
            slots += Math.ceilDiv(gap, entry.maxStackSize);
        }
        int free = 0;
        int available = 0;
        Inventory inventory = ctx.client.player.getInventory();
        for (int index = 0; index < Inventory.INVENTORY_SIZE; index++) {
            ItemStack stack = inventory.getItem(index);
            if (stack.isEmpty()) free++;
            else if (QuickShulkerIntegration.isOpenableShulkerBox(stack)) {
                if (ctx.extractionBoxSlots.contains(index) || ctx.isWantedNow(stack.getItem())
                        || delivering && !ctx.delivery.usableBox(stack)) continue;
                List<ItemStack> contents = ItemUtil.contentsOf(stack);
                available += Math.max(0, BOX_SLOTS - contents.size());
            } else if (ctx.requirements.contains(stack.getItem()) && stack.getItem().canFitInsideContainerItems()
                    && (!delivering || ctx.delivery.available(stack.getItem(), ctx.targetFor(stack.getItem()),
                    ItemUtil.countEverywhere(ctx.client.player, stack.getItem())) > 0)) {
                slots++;
            }
        }
        return boxesNeeded(slots, available, free);
    }
}
