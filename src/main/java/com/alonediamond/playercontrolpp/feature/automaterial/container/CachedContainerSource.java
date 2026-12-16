package com.alonediamond.playercontrolpp.feature.automaterial.container;

import com.alonediamond.playercontrolpp.feature.automaterial.GatherContext;
import com.alonediamond.playercontrolpp.integration.ChestTrackerIntegration;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 备货和建造续料共享的缓存查询边界：当前维度、有限范围、去重。 */
public final class CachedContainerSource {
    private final ChestTrackerIntegration tracker = ChestTrackerIntegration.getInstance();
    public record Scope(int range, String error) {}

    public Scope scope(int limit) {
        if (!tracker.isLoaded() || !tracker.hasLoadedMemoryBank() || tracker.getCurrentDimensionKey() == null) {
            return new Scope(0, "playercontrolpp.message.baritone.no_cache");
        }
        int range = tracker.getSearchRange();
        if (range < 0) range = tracker.getListRange();
        if (range < 0) return new Scope(0, "playercontrolpp.message.baritone.no_cache");
        if (limit > 0) range = Math.min(range, limit);
        if (range == Integer.MAX_VALUE) return new Scope(0, "playercontrolpp.message.baritone.range_infinite");
        return new Scope(range, null);
    }

    public ChestTrackerIntegration.LooseStockScan scanLoose(GatherContext ctx, BlockPos origin, Set<Item> items) {
        Minecraft mc = ctx.client;
        Scope scope = scope(0);
        if (mc.level == null || scope.error() != null) return ChestTrackerIntegration.UNAVAILABLE_LOOSE_SCAN;
        // 整单传空集合，一次扫描同时保留成品与后续可能用到的原料。
        return tracker.scanLoose(origin, scope.range(), items, GatherMarks.forbidden(ctx));
    }

    public List<BlockPos> find(Minecraft mc, Item item, int range, boolean boxesFirst, boolean includeBoxes, Set<BlockPos> excluded) {
        BlockPos origin = mc.player.blockPosition();
        Set<BlockPos> found = new LinkedHashSet<>();
        if (boxesFirst && includeBoxes) found.addAll(tracker.searchShulkerBoxWithItem(item, origin, range, excluded));
        found.addAll(tracker.searchItem(item, origin, range, excluded));
        if (!boxesFirst && includeBoxes) found.addAll(tracker.searchShulkerBoxWithItem(item, origin, range, excluded));
        found.removeIf(pos -> GatherMarks.matches(mc.level, pos, excluded));
        return new ArrayList<>(found);
    }
}
