package com.alonediamond.playercontrolpp.feature.automaterial.container;

import com.alonediamond.playercontrolpp.inventory.ContainerMenus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.ToIntFunction;

/** 固定计划的一次同箱取料。货源、菜单和各物品的点击额度随这一步一起失效。 */
public final class LooseAcquisition {
    private record Quota(int target, int remaining) {}

    private final ClientLevel level;
    private final BlockPos source;
    private final ToIntFunction<Item> countPlain;
    private final Map<Item, Quota> quotas = new LinkedHashMap<>();
    private Block block;
    private AbstractContainerMenu menu;

    public LooseAcquisition(ClientLevel level, BlockPos source, Map<Item, Integer> amounts,
                            ToIntFunction<Item> countPlain) {
        this.level = level;
        this.source = source.immutable();
        this.countPlain = countPlain;
        amounts.forEach((item, amount) -> quotas.put(item, new Quota(countPlain.applyAsInt(item) + amount, amount)));
    }

    public BlockPos source() {
        return source;
    }

    /** 点击额度用完仍有可能被服务器回滚，必须用实时散装量另行判定是否取齐。 */
    public boolean satisfied() {
        for (Map.Entry<Item, Quota> entry : quotas.entrySet()) {
            if (countPlain.applyAsInt(entry.getKey()) < entry.getValue().target()) return false;
        }
        return true;
    }

    Map<Item, Integer> gaps() {
        Map<Item, Integer> gaps = new LinkedHashMap<>();
        quotas.forEach((item, quota) -> {
            int gap = quota.target() - countPlain.applyAsInt(item);
            int allowed = Math.min(quota.remaining(), gap);
            if (allowed > 0) gaps.put(item, allowed);
        });
        return gaps;
    }

    /** 先扣点击上限，预测未生效或玩家移走散装时也不会再从箱里拿超。 */
    void spend(Item item, int amount) {
        quotas.computeIfPresent(item, (key, quota) -> new Quota(quota.target(), quota.remaining() - amount));
    }

    boolean beginOpen(Minecraft client, BlockPos position) {
        menu = null;
        block = null;
        if (client.level != level || !source.equals(position)
                || ContainerMenus.isOpen(client) || client.player.isSecondaryUseActive()) return false;
        Block candidate = level.getBlockState(position).getBlock();
        if (!ContainerMenus.isPlainStorageBlock(candidate)) return false;
        block = candidate;
        return true;
    }

    boolean blockCurrent(Minecraft client, BlockPos target) {
        return block != null && client.level == level && source.equals(target)
                && level.getBlockState(source).getBlock() == block;
    }

    void acceptMenu(AbstractContainerMenu opened) {
        menu = opened;
    }

    boolean ownsMenu(AbstractContainerMenu current) {
        return menu == current;
    }
}
