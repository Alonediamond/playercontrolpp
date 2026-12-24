package com.alonediamond.playercontrolpp.feature;

import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.integration.ChestTrackerIntegration;
import com.alonediamond.playercontrolpp.interaction.BlockInteraction;
import com.alonediamond.playercontrolpp.interaction.ContainerOpenWait;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.Block;

import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** 两种缓存共用白名单、开箱参数和写库路径。扫描队列、访问记录和关箱时机各自维护。 */
final class ContainerCacheAccess {
    private static final int OPEN_WAIT_TICKS = 10;
    private static final int EMPTY_MENU_GRACE_TICKS = 2;
    private static Set<Block> whitelist = Set.of();
    private static List<String> whitelistIds = List.of();

    private ContainerCacheAccess() {}

    static ContainerOpenWait newOpenWait() {
        return new ContainerOpenWait(OPEN_WAIT_TICKS, EMPTY_MENU_GRACE_TICKS);
    }

    /** 只在配置变化时解析，扫描内层循环直接按方块实例查询，避免逐个构建 ID 字符串。 */
    static Set<Block> whitelistedBlocks() {
        List<String> configured = Configs.CacheNearbySettings.CONTAINER_WHITELIST.getStrings();
        if (configured.equals(whitelistIds)) return whitelist;

        Set<String> ids = new HashSet<>(configured);
        Set<Block> resolved = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Block block : BuiltInRegistries.BLOCK) {
            if (ids.contains(BuiltInRegistries.BLOCK.getKey(block).toString())) {
                resolved.add(block);
            }
        }
        whitelistIds = List.copyOf(configured);
        whitelist = Collections.unmodifiableSet(resolved);
        return whitelist;
    }

    static void open(Minecraft client, BlockPos target) {
        if (client.player == null || client.gameMode == null) return;
        BlockInteraction.useNearestFace(client, target);
    }

    /** GUI 被屏蔽时 ChestTracker 无法通过关闭界面写库，必须在关菜单之前提交内容。 */
    static boolean save(Minecraft client, BlockPos target) {
        if (target == null) return false;
        AbstractContainerMenu menu = client.player.containerMenu;
        if (menu == client.player.inventoryMenu) return false;
        return ChestTrackerIntegration.getInstance().cacheContainer(
                client.level, target, client.level.getBlockState(target), menu);
    }
}
