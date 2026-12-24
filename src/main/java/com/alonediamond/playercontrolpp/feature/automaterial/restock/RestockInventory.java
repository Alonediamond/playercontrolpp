package com.alonediamond.playercontrolpp.feature.automaterial.restock;

import com.alonediamond.playercontrolpp.compat.SlotActionCompat;
import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.integration.QuickShulkerIntegration;
import com.alonediamond.playercontrolpp.inventory.SlotTransfer;
import com.alonediamond.playercontrolpp.util.ItemUtil;
import com.alonediamond.playercontrolpp.util.PlayerUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Deque;

/** 续料的实际槽位操作。盒内物品必须先取到背包，才能抵扣 builder 的散装需求。 */
final class RestockInventory {
    private final QuickShulkerIntegration quickShulker = QuickShulkerIntegration.getInstance();
    private final Deque<Integer> shulkerQueue = new ArrayDeque<>();
    private final RestockMaterials materials;
    private final RestockCycle cycle;

    RestockInventory(RestockMaterials materials, RestockCycle cycle) {
        this.materials = materials;
        this.cycle = cycle;
    }

    boolean canUseShulkers() {
        return Configs.Restocks.RESTOCK_SHULKER_MODE.getBooleanValue() && quickShulker.isLoaded();
    }

    boolean anythingStillNeeded(Minecraft mc) {
        return materials.anyMissing(item -> ItemUtil.countLoose(mc.player, item));
    }

    private boolean containsNeededMaterial(Minecraft mc, ItemStack box) {
        return materials.boxContainsMissing(box, item -> ItemUtil.countLoose(mc.player, item));
    }

    void clearShulkers() {
        shulkerQueue.clear();
    }

    int collectShulkerCandidates(Minecraft mc) {
        shulkerQueue.clear();
        Inventory inventory = mc.player.getInventory();
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (QuickShulkerIntegration.isOpenableShulkerBox(stack) && containsNeededMaterial(mc, stack)) {
                shulkerQueue.addLast(slot);
            }
        }
        return shulkerQueue.size();
    }

    /** 调用前已确认是玩家自己的菜单。前一个盒子取完后，剩下的候选可能已经不再需要。 */
    boolean openNextShulker(Minecraft mc) {
        Inventory inventory = mc.player.getInventory();
        while (!shulkerQueue.isEmpty()) {
            int slot = shulkerQueue.removeFirst();
            ItemStack stack = inventory.getItem(slot);
            if (!QuickShulkerIntegration.isOpenableShulkerBox(stack) || !containsNeededMaterial(mc, stack)) {
                continue;
            }
            int menuSlot = QuickShulkerIntegration.menuSlotForInventorySlot(slot);
            if (quickShulker.openShulkerBox(menuSlot)) return true;
        }
        return false;
    }

    /** 世界容器先取散装；随身开盒只调用 takeLoose，不能再次带走含料盒。 */
    boolean takeFromContainer(Minecraft mc, AbstractContainerMenu menu) {
        if (takeLoose(mc, menu)) return true;
        if (!canUseShulkers() || !cycle.canTakeShulker()) return false;
        for (Slot slot : menu.slots) {
            if (slot.container == mc.player.getInventory()) continue;
            ItemStack stack = slot.getItem();
            if (stack.isEmpty() || !ItemUtil.isShulkerBox(stack) || !containsNeededMaterial(mc, stack)) continue;
            try {
                if (SlotTransfer.toPlayer(mc, slot, 1) == 0) continue;
                cycle.recordShulker();
                return true;
            } catch (Exception ignored) {
                // 扫描后槽位可能失效，继续检查同菜单的下一格。
            }
        }
        return false;
    }

    boolean takeLoose(Minecraft mc, AbstractContainerMenu menu) {
        RestockMaterials.Selection selection = materials.selectLooseStack(menu.slots,
                slot -> slot.container != mc.player.getInventory(), item -> ItemUtil.countLoose(mc.player, item));
        if (selection == null) return false;

        try {
            int before = ItemUtil.countLoose(mc.player, selection.item());
            SlotTransfer.toPlayer(mc, selection.slot(), materials.gapFor(selection.item(), before));
            // 这里只记录客户端预测的进展。冷却后重新读取当前库存，不复用点击前的选择。
            if (ItemUtil.countLoose(mc.player, selection.item()) > before) {
                cycle.recordTake();
                return true;
            }
        } catch (Exception ignored) {
            // 扫描后槽位可能失效，交给菜单的连续空转计数处理。
        }
        return false;
    }

    /** 只向空快捷栏格移动，避免把 builder 要用的工具换掉。 */
    int promoteToHotbar(Minecraft mc) {
        if (materials.wantedItems().isEmpty() || mc.player == null) return 0;
        if (mc.player.containerMenu != mc.player.inventoryMenu) return 0;

        Inventory inventory = mc.player.getInventory();
        int moved = 0;
        for (Item item : materials.wantedItems()) {
            int source = firstSlot(inventory, item);
            if (source < PlayerUtil.HOTBAR_SIZE) continue; // 未找到，或快捷栏已经有该物品
            int target = emptyHotbarSlot(inventory);
            if (target < 0) break;

            // 仅在 InventoryMenu 操作，主背包槽号与菜单槽号相同，交换按钮使用快捷栏下标。
            SlotActionCompat.swapWithHotbar(mc, mc.player.inventoryMenu.containerId, source, target);
            moved++;
        }
        return moved;
    }

    private static int firstSlot(Inventory inventory, Item item) {
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (ItemUtil.is(inventory.getItem(slot), item)) return slot;
        }
        return -1;
    }

    private static int emptyHotbarSlot(Inventory inventory) {
        for (int slot = 0; slot < PlayerUtil.HOTBAR_SIZE; slot++) {
            if (inventory.getItem(slot).isEmpty()) return slot;
        }
        return -1;
    }
}
