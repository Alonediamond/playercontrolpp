package com.alonediamond.playercontrolpp.feature.automaterial.crafting;

import com.alonediamond.playercontrolpp.compat.CraftingRecipes;
import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.config.choice.RawMaterialMode;
import com.alonediamond.playercontrolpp.feature.automaterial.GatherContext;
import com.alonediamond.playercontrolpp.feature.automaterial.container.CachedContainerSource;
import com.alonediamond.playercontrolpp.feature.automaterial.container.GatherMarks;
import com.alonediamond.playercontrolpp.feature.automaterial.mining.KnownMiningSurvey;
import com.alonediamond.playercontrolpp.feature.automaterial.mining.MiningSources;
import com.alonediamond.playercontrolpp.integration.ChestTrackerIntegration;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/** 每批重新估价：自有富余、有限范围缓存、递归合成、已知可挖来源，依次增加成本。 */
final class RecipePlanner {
    private static final double UNAVAILABLE = Double.POSITIVE_INFINITY;
    private static final int MAX_ESTIMATE_DEPTH = 3;
    // 排序成本不是预计秒数：优先自有富余，其次缓存，再合成或挖矿。
    private static final double OWNED_ITEM_COST = 0.001;
    private static final double CONTAINER_VISIT_COST = 10;
    private static final double CACHED_ITEM_COST = 0.05;
    private static final double CRAFTING_COST = 100;
    private static final double MINING_START_COST = 1_000;
    private static final double MINED_ITEM_COST = 20;
    private static final double DEPTH_LIMIT_COST = 100_000;
    private final GatherContext ctx;
    private final ToIntFunction<Item> reserved;
    private final Map<Item, List<ChestTrackerIntegration.Stock>> stocks = new HashMap<>();
    private final Map<Item, List<CraftingRecipes.Plan>> recipes = new HashMap<>();
    private final Map<Item, Integer> accounted = new HashMap<>();
    private Map<String, List<BlockPos>> knownMining;
    private boolean awaitingSurvey;
    private record Estimate(Item item, int amount, int depth, Set<Item> path) {}
    private final Map<Estimate, Double> estimates = new HashMap<>();

    RecipePlanner(GatherContext ctx, ToIntFunction<Item> reserved) {
        this.ctx = ctx;
        this.reserved = reserved;
        CachedContainerSource.Scope scope = new CachedContainerSource().scope(0);
        if (scope.error() == null) {
            boolean boxes = Configs.BaritoneSettings.RECOGNIZE_MIXED_SHULKER_BOX.getBooleanValue();
            for (ChestTrackerIntegration.Stock stock : ChestTrackerIntegration.getInstance().stockSnapshot(
                    ctx.client.player.blockPosition(), scope.range(), boxes, GatherMarks.forbidden(ctx))) {
                stocks.computeIfAbsent(stock.item(), ignored -> new ArrayList<>()).add(stock);
            }
        }
    }

    RecipeAllocation choose(Item item, int count) {
        Set<Item> path = new HashSet<>();
        path.add(item);
        return RecipeAllocation.choose(recipesFor(item), count,
                (ingredient, amount) -> estimate(ingredient, amount, 0, path));
    }

    double ingredientCost(Item item, int count) {
        return estimate(item, count, 0, new HashSet<>());
    }

    boolean awaitingSurvey() { return awaitingSurvey; }

    private List<CraftingRecipes.Plan> recipesFor(Item item) {
        return recipes.computeIfAbsent(item, key -> CraftingRecipes.findAll(ctx.client, key));
    }

    private double estimate(Item item, int amount, int depth, Set<Item> path) {
        Estimate key = new Estimate(item, amount, depth, Set.copyOf(path));
        Double existing = estimates.get(key);
        if (existing != null) return existing;
        double result = estimateUncached(item, amount, depth, path);
        estimates.put(key, result);
        return result;
    }

    private double estimateUncached(Item item, int amount, int depth, Set<Item> path) {
        if (path.contains(item)) return UNAVAILABLE;
        int target = RecipeAllocation.target(reserved.applyAsInt(item), amount);
        int missing = Math.max(0, target - accounted.computeIfAbsent(item, ctx::countAccounted));
        if (missing == 0) return amount * OWNED_ITEM_COST;
        double cacheCost = 0;
        RemainderStock protection = ctx.remainderStock;
        long knownSurplus = protection == null ? Integer.MAX_VALUE : protection.canWithdraw(item, 0);
        for (ChestTrackerIntegration.Stock stock : stocks.getOrDefault(item, List.of())) {
            int take = Math.min(missing, stock.count());
            if (protection != null && protection.protects(item)) {
                long available = Math.max(knownSurplus, protection.visibleSurplus(item, stock.count()));
                take = (int) Math.min(take, available);
                knownSurplus = Math.max(0, knownSurplus - take);
            }
            if (take <= 0) continue;
            double distance = Math.sqrt(stock.position().distSqr(ctx.client.player.blockPosition()));
            cacheCost += CONTAINER_VISIT_COST + distance + take * CACHED_ITEM_COST;
            missing -= take;
            if (missing == 0) return cacheCost;
        }
        if (depth >= MAX_ESTIMATE_DEPTH) return cacheCost + DEPTH_LIMIT_COST + missing;
        double fallback = UNAVAILABLE;
        if (Configs.BaritoneSettings.RAW_MATERIAL_CRAFT_MODE.getOptionListValue() == RawMaterialMode.WORLD_SEARCH
                && canMine(item)) {
            fallback = MINING_START_COST + missing * MINED_ITEM_COST;
        }
        path.add(item);
        RecipeAllocation allocation = RecipeAllocation.choose(recipesFor(item), missing,
                (child, needed) -> estimate(child, needed, depth + 1, path));
        path.remove(item);
        if (allocation != null) fallback = Math.min(fallback, CRAFTING_COST + allocation.cost());
        return cacheCost + fallback;
    }

    private boolean canMine(Item item) {
        if (MiningSources.blocksFor(item).isEmpty()) return false;
        if (knownMining == null) {
            KnownMiningSurvey.Status survey = MiningSources.survey();
            awaitingSurvey |= !survey.ready();
            knownMining = survey.positions();
        }
        int radius = Configs.BaritoneSettings.MINING_SEARCH_RADIUS.getIntegerValue();
        BlockPos origin = ctx.client.player.blockPosition();
        return MiningSources.blocksFor(item).stream()
                .anyMatch(id -> knownMining.getOrDefault(id, List.of()).stream()
                        .anyMatch(pos -> pos.distSqr(origin) <= (long) radius * radius));
    }
}
