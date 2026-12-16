package com.alonediamond.playercontrolpp.feature.automaterial;

import com.alonediamond.playercontrolpp.integration.CachedLooseStockScan;
import com.alonediamond.playercontrolpp.integration.CachedLooseStockScan.Storage;
import com.alonediamond.playercontrolpp.integration.ChestTrackerIntegration.Stock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

final class CachedLooseStockRegression {
    private CachedLooseStockRegression() {}

    static int run() {
        BlockPos primary = new BlockPos(1, 64, 0);
        BlockPos connected = new BlockPos(2, 64, 0);
        ItemStack ordinary = new ItemStack(Items.OAK_PLANKS, 5);
        ItemStack renamed = new ItemStack(Items.OAK_PLANKS, 20);
        renamed.set(DataComponents.CUSTOM_NAME, Component.literal("reserve"));
        Storage first = new Storage(primary, Blocks.CHEST, List.of(connected), List.of(ordinary, renamed));
        List<Storage> memories = List.of(first,
                new Storage(connected, Blocks.CHEST, List.of(primary), List.of(ordinary)),
                new Storage(new BlockPos(12, 64, 0), Blocks.BARREL, List.of(), List.of(ordinary)),
                new Storage(new BlockPos(3, 64, 0), Blocks.HOPPER, List.of(), List.of(ordinary)));
        CachedLooseStockScan<Storage> scan = new CachedLooseStockScan<>(
                new BlockPos(0, 64, 0), 10, Set.of(Items.OAK_PLANKS), memories.iterator(),
                Function.identity(), () -> true);
        List<Stock> stock;
        do {
            stock = scan.tick();
        } while (stock == null);
        check(stock.equals(List.of(new Stock(Items.OAK_PLANKS, 5, primary))),
                "只计有限范围内的普通木板，双箱不重复计入");

        AtomicBoolean current = new AtomicBoolean(true);
        CachedLooseStockScan<Storage> stale = new CachedLooseStockScan<>(
                new BlockPos(0, 64, 0), 10, Set.of(Items.OAK_PLANKS),
                Collections.nCopies(1200, first).iterator(), Function.identity(), current::get);
        check(stale.tick() == null, "大缓存的扫描跨 tick 推进");
        current.set(false);
        check(stale.tick().isEmpty() && !stale.valid(), "缓存世代变化丢弃已采集的库存");
        List<Storage> warehouse = new ArrayList<>();
        for (int i = 0; i < 520; i++) {
            warehouse.add(new Storage(new BlockPos(i, 64, 0), Blocks.BARREL, List.of(), Collections.nCopies(17, ordinary)));
        }
        CachedLooseStockScan<Storage> large = new CachedLooseStockScan<>(primary, 600, Set.of(Items.OAK_PLANKS),
                warehouse.iterator(), Function.identity(), () -> true);
        do {
            stock = large.tick();
        } while (stock == null);
        check(stock.size() == 520 && stock.stream().mapToInt(Stock::count).sum() == 520 * 17 * 5,
                "超过旧 8192 个扫描步骤和 512 条货源后仍完整交付库存");
        current.set(true);
        Storage material = new Storage(primary, Blocks.BARREL, List.of(),
                List.of(ordinary, renamed, new ItemStack(Items.STICK, 3)));
        CachedLooseStockScan<Storage> whole = new CachedLooseStockScan<>(primary, 10, Set.of(),
                List.of(material).iterator(), Function.identity(), current::get);
        do {
            stock = whole.tick();
        } while (stock == null);
        check(stock.equals(List.of(new Stock(Items.OAK_PLANKS, 5, primary), new Stock(Items.STICK, 3, primary))),
                "整单首轮同时捕获成品和原料，跳过自定义物品");
        check(whole.tick() == stock, "同一批再次读取复用冻结库存");
        current.set(false);
        check(whole.tick().isEmpty() && !whole.valid(), "转换配方期间缓存库切换，旧结果不能复用");
        for (BlockPos marked : List.of(primary, connected)) {
            CachedLooseStockScan<Storage> filtered = new CachedLooseStockScan<>(primary, 8, Set.of(), Set.of(marked),
                    memories.iterator(), Function.identity(), () -> true);
            do {
                stock = filtered.tick();
            } while (stock == null);
            check(stock.isEmpty(), "黑名单屏蔽双箱任意一侧的成品和原料");
        }
        return 9;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
