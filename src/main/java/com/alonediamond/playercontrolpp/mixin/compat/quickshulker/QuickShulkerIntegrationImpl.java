package com.alonediamond.playercontrolpp.mixin.compat.quickshulker;

import com.alonediamond.playercontrolpp.integration.QuickShulkerIntegration;

import net.kyrptonaught.quickshulker.QuickShulkerMod;
import net.kyrptonaught.quickshulker.api.Util;
import net.kyrptonaught.quickshulker.config.ConfigOptions;
import net.kyrptonaught.quickshulker.network.OpenShulkerPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/** QuickShulker 的可选直连实现。 */
@Mixin(QuickShulkerIntegration.class)
public abstract class QuickShulkerIntegrationImpl {

    @Overwrite(remap = false)
    public boolean isLoaded() {
        return true;
    }

    @Overwrite(remap = false)
    public boolean canRequestOpen(ItemStack stack) {
        try {
            // 开关在初始化时决定注册哪些物品。改完配置尚未重启时，两者可能不一致。
            ConfigOptions config = QuickShulkerMod.getConfig();
            if (stack.getItem() == Items.CRAFTING_TABLE && !config.quickCraftingTables) return false;
            if (stack.getItem() == Items.STONECUTTER && !config.quickStonecutter) return false;
            return !stack.isEmpty() && Util.isOpenableItem(stack);
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    @Overwrite(remap = false)
    public boolean openShulkerBox(int menuSlot) {
        Minecraft mc = Minecraft.getInstance();
        if (!canOpenFromInventory(mc)) return false;
        Player player = mc.player;
        if (menuSlot < 0 || menuSlot >= player.inventoryMenu.slots.size()) return false;
        if (!canRequestOpen(player.inventoryMenu.getSlot(menuSlot).getItem())) return false;
        try {
            OpenShulkerPacket.sendOpenPacket(menuSlot);
            return true;
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    /**
     * @return 现在传物品栏空间的槽位索引会不会被正确解析，也就是当前打开的容器是否为玩家自己的物品栏菜单。
     */
    @Overwrite(remap = false)
    public boolean canOpenFromInventory(Minecraft mc) {
        return mc.player != null && mc.player.containerMenu == mc.player.inventoryMenu;
    }
}
