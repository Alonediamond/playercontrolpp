package com.alonediamond.playercontrolpp.feature.automaterial.container;

import com.alonediamond.playercontrolpp.feature.automaterial.GatherContext;
import com.alonediamond.playercontrolpp.inventory.InventoryCounts;
import com.alonediamond.playercontrolpp.inventory.SlotTransfer;
import com.alonediamond.playercontrolpp.util.ItemUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/** 每次只操作一个来源槽和一个目的槽。点击预测经过等待、双向核对后才能记入交付。 */
record StorageTransfer(Slot from, Slot to, ItemStack original, int destinationCount,
                       int count, Map<Item, Integer> credit) {
    boolean click(Minecraft mc) {
        return SlotTransfer.between(mc, from, to, count);
    }

    boolean verified() {
        return matches(from.getItem(), original.getCount() - count)
                && matches(to.getItem(), destinationCount + count);
    }

    private boolean matches(ItemStack current, int expected) {
        return expected == 0 ? current.isEmpty() : current.getCount() == expected
                && ItemStack.isSameItemSameComponents(current, original);
    }

    static StorageTransfer emptyBox(GatherContext ctx, AbstractContainerMenu menu) {
        for (Slot from : menu.slots) {
            ItemStack box = from.getItem();
            if (SlotTransfer.isPlayerSlot(ctx.client, from) || !from.mayPickup(ctx.client.player)
                    || !ctx.delivery.usableBox(box) || !ItemUtil.contentsOf(box).isEmpty()) continue;
            Slot to = destination(ctx.client, menu, box, true);
            if (to != null) return new StorageTransfer(from, to, box.copy(), to.getItem().getCount(), 1, Map.of());
        }
        return null;
    }

    static boolean hasDelivery(GatherContext ctx) {
        return delivery(ctx, null) != null;
    }

    /** menu 为空时只检查可交付库存。装满背包时也能去空的交付箱。 */
    static StorageTransfer delivery(GatherContext ctx, AbstractContainerMenu menu) {
        Minecraft mc = ctx.client;
        Inventory inventory = mc.player.getInventory();
        InventoryCounts counts = InventoryCounts.capture(inventory::getItem, ctx.extractionBoxSlots);
        Map<Item, Integer> available = ctx.delivery.allowances(ctx, counts);
        if (available.isEmpty()) return null;
        AbstractContainerMenu source = menu == null ? mc.player.inventoryMenu : menu;
        for (Slot from : source.slots) {
            ItemStack stack = from.getItem();
            if (!SlotTransfer.isPlayerSlot(mc, from) || stack.isEmpty() || !from.mayPickup(mc.player)
                    || ctx.extractionBoxSlots.contains(from.getContainerSlot())) continue;
            int limit;
            Map<Item, Integer> contents;
            if (ItemUtil.isShulkerBox(stack)) {
                contents = ctx.delivery.boxContents(stack, available, counts);
                if (contents.isEmpty()) continue;
                limit = 1;
            } else {
                if (!DeliveryLedger.plainMaterial(stack)) continue;
                limit = Math.min(stack.getCount(), available.getOrDefault(stack.getItem(), 0));
                if (ctx.remainderStock != null && ctx.remainderStock.protects(stack.getItem())) {
                    int spare = ItemUtil.countPlainLoose(mc.player, stack.getItem()) - ctx.remainderStock.carriedFloor(stack.getItem());
                    limit = Math.min(limit, spare);
                }
                if (limit <= 0) continue;
                contents = Map.of();
            }
            Slot to = menu == null ? null : destination(mc, menu, stack, false);
            if (menu != null && to == null) continue;
            int amount = to == null ? limit : Math.min(limit, SlotTransfer.space(to, stack));
            Map<Item, Integer> credit = contents.isEmpty() ? Map.of(stack.getItem(), amount) : contents;
            return new StorageTransfer(from, to, stack.copy(), to == null ? 0 : to.getItem().getCount(), amount, credit);
        }
        return null;
    }

    private static Slot destination(Minecraft mc, AbstractContainerMenu menu, ItemStack stack, boolean player) {
        Slot empty = null;
        for (Slot slot : menu.slots) {
            if (SlotTransfer.isPlayerSlot(mc, slot) != player || SlotTransfer.space(slot, stack) == 0) continue;
            if (slot.hasItem()) return slot;
            if (empty == null) empty = slot;
        }
        return empty;
    }
}
