package com.alonediamond.playercontrolpp.feature.automaterial.container;

import com.alonediamond.playercontrolpp.integration.BaritoneOverrides;
import com.alonediamond.playercontrolpp.inventory.InventoryCounts;
import java.util.Collections;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import com.alonediamond.playercontrolpp.compat.RegistryCompat;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

public final class StorageRegression {
    private int checks;

    public static int run() {
        StorageRegression test = new StorageRegression();
        test.supply();
        test.delivery();
        test.fixedAcquisition();
        test.verifyBothSlots();
        test.temporarySettings();
        return test.checks;
    }

    private void supply() {
        check(BoxSupplyPlan.boxesNeeded(0, 0, 36) == 0, "无需求不拿盒");
        check(BoxSupplyPlan.boxesNeeded(27, 0, 8) == 1, "整盒取整边界");
        check(BoxSupplyPlan.boxesNeeded(28, 0, 8) == 2, "余量另需一盒");
        check(BoxSupplyPlan.boxesNeeded(28, 1, 8) == 1, "已有可用槽抵扣");
        check(BoxSupplyPlan.boxesNeeded(200, 0, 6) == 0, "留出六格操作空间");
        check(BoxSupplyPlan.boxesNeeded(200, 0, 7) == 1, "最多取到保留格边界");
        check(BoxSupplyPlan.boxesNeeded(5_000_000_000L, 1, 36) == 18, "大量需求不溢出且占用不超过空格的一半");
    }

    private void fixedAcquisition() {
        Map<Item, Integer> plain = new HashMap<>();
        plain.put(Items.STONE, 12);
        BlockPos.MutableBlockPos source = new BlockPos.MutableBlockPos(3, 4, 5);
        // 只验证数量，不打开世界里的真实菜单。
        LooseAcquisition acquisition = new LooseAcquisition(null, source, Map.of(Items.STONE, 5, Items.DIRT, 2),
                item -> plain.getOrDefault(item, 0));
        source.set(0, 0, 0);
        check(acquisition.source().equals(new BlockPos(3, 4, 5)), "绑定位置不随原游标移动");
        check(acquisition.gaps().equals(Map.of(Items.STONE, 5, Items.DIRT, 2)), "只取相对初始散装的新增量");
        acquisition.spend(Items.STONE, 3);
        plain.put(Items.STONE, 16);
        check(acquisition.gaps().get(Items.STONE) == 1, "额外入包可缩小本步缺口");
        plain.put(Items.STONE, 10);
        check(acquisition.gaps().equals(Map.of(Items.STONE, 2, Items.DIRT, 2)), "回滚不恢复额度，其他材料独立记账");
        acquisition.spend(Items.STONE, 2);
        acquisition.spend(Items.DIRT, 2);
        plain.put(Items.DIRT, 2);
        check(acquisition.gaps().isEmpty() && !acquisition.satisfied(), "点击额度耗尽不代表已经取齐");
        plain.put(Items.STONE, 17);
        check(acquisition.satisfied(), "后续同步确实到货才能推进");
    }

    private void delivery() {
        DeliveryLedger ledger = new DeliveryLedger();
        ItemStack original = box(new ItemStack(Items.DIRT, 8));
        ledger.begin(i -> switch (i) {
            case 0 -> new ItemStack(Items.STONE, 12);
            case 1 -> original;
            default -> ItemStack.EMPTY;
        });
        check(ledger.available(Items.STONE, 76, 60) == 48, "只交付本次新增量");
        check(ledger.available(Items.STONE, 76, 120) == 64, "不把追溯投入当清单交付");
        check(ledger.available(Items.DIRT, 8, 8) == 0 && !ledger.usableBox(original.copy()), "开局盒内库存受保护");
        check(!DeliveryLedger.plainMaterial(new ItemStack(Items.DIAMOND_PICKAXE)), "工具不交付");
        ItemStack named = new ItemStack(Items.SHULKER_BOX);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("private"));
        check(!ledger.usableBox(named), "跳过命名盒");
        check(ledger.usableBox(new ItemStack(RegistryCompat.item(Identifier.parse("minecraft:blue_shulker_box")))), "接受普通染色空盒");
        ItemStack full = box(Collections.nCopies(27, new ItemStack(Items.STONE, 64)).toArray(ItemStack[]::new));
        InventoryCounts inventory = InventoryCounts.capture(i -> switch (i) {
            case 0 -> new ItemStack(Items.STONE, 12);
            case 1 -> full;
            default -> ItemStack.EMPTY;
        }, Set.of());
        check(ledger.boxContents(full, Map.of(Items.STONE, 900), inventory).equals(Map.of(Items.STONE, 900)),
                "整盒取货超量也能卸货，只抵实际缺口");
        ItemStack mixed = box(new ItemStack(Items.STONE, 1), new ItemStack(Items.DIRT, 1));
        check(ledger.boxContents(mixed, Map.of(Items.STONE, 10), inventory).isEmpty(), "混有其他物品的盒子整盒保留");
        ItemStack packed = box(new ItemStack(Items.STONE, 10), new ItemStack(Items.STONE, 10));
        check(ledger.boxContents(packed, Map.of(Items.STONE, 15), inventory).isEmpty(), "同物品多个堆合并核验");
        Map<Item, Integer> shipment = ledger.boxContents(packed, Map.of(Items.STONE, 20), inventory);
        check(shipment.equals(Map.of(Items.STONE, 20)), "纯成品盒逐项记账");
        ledger.confirm(shipment, BlockPos.ZERO, BlockPos.ZERO.east());
        check(ledger.accounted(Items.STONE, 56) == 76, "已交付抵扣缺口");
        check(ledger.available(Items.STONE, 76, 64) == 44, "重复交付不超过清单");
        check(ledger.accounted(Items.STONE, Integer.MAX_VALUE) == Integer.MAX_VALUE, "大清单计数不溢出");
        ledger.beginBatch(i -> switch (i) {
            case 0 -> new ItemStack(Items.DIRT, 32);
            case 1 -> original;
            default -> ItemStack.EMPTY;
        }, Set.of(1));
        check(ledger.available(Items.DIRT, 48, 48) == 16, "批次之间拾取的私人材料保留");
        check(ledger.accounted(Items.STONE, 0) == 20, "换批保留交付计数");
        check(ledger.destinations().equals(Set.of(BlockPos.ZERO, BlockPos.ZERO.east())), "交付后两半双箱都不能重复取货");
        ledger.clear();
        check(ledger.destinations().isEmpty(), "新任务不继承旧交付地址");
        check(ledger.accounted(Items.STONE, 56) == 56, "主动停止清除本次交付");
    }

    private void verifyBothSlots() {
        SimpleContainer inventory = new SimpleContainer(2);
        Slot source = new Slot(inventory, 0, 0, 0);
        Slot target = new Slot(inventory, 1, 0, 0);
        StorageTransfer transfer = new StorageTransfer(source, target, new ItemStack(Items.STONE, 20), 5, 8, Map.of(Items.STONE, 8));
        source.set(new ItemStack(Items.STONE, 12));
        target.set(new ItemStack(Items.STONE, 13));
        check(transfer.verified(), "双向核对拆堆转移");
        target.set(new ItemStack(Items.STONE, 5));
        check(!transfer.verified(), "目标回滚不记账");
        target.set(new ItemStack(Items.DIRT, 13));
        check(!transfer.verified(), "数量相同但物品变化不记账");
        target.set(new ItemStack(Items.STONE, 13));
        source.set(new ItemStack(Items.STONE, 20));
        check(!transfer.verified(), "来源回滚不记账");
    }

    private void temporarySettings() {
        for (boolean original : List.of(true, false)) {
            AtomicReference<Boolean> allow = new AtomicReference<>(original);
            BaritoneOverrides.protect(true);
            BaritoneOverrides.install(allow::get, allow::set, BaritoneOverrides::mining);
            check(!allow.get() && BaritoneOverrides.blockForcedBreak(), "保护寻路");
            BaritoneOverrides.mining(true);
            check(allow.get() && !BaritoneOverrides.blockForcedBreak(), "只放行挖原料");
            BaritoneOverrides.suspend();
            check(allow.get() == original, "保存时写玩家设置");
            BaritoneOverrides.resume();
            check(allow.get(), "保存后恢复挖矿权限");
            BaritoneOverrides.mining(false);
            check(!allow.get(), "离开矿点继续保护");
            AtomicReference<Boolean> place = new AtomicReference<>(true);
            check(BaritoneOverrides.beginPickup() && !BaritoneOverrides.beginPickup(), "掉落物移动只建立一层保护");
            BaritoneOverrides.install(place::get, place::set, () -> false);
            check(!allow.get() && !place.get(), "拾取时禁止破坏和搭路");
            BaritoneOverrides.suspend();
            check(allow.get() == original && place.get(), "拾取中的保存写出两层原值");
            BaritoneOverrides.resume();
            BaritoneOverrides.endPickup();
            check(!allow.get() && place.get() && BaritoneOverrides.blockForcedBreak(), "拾取结束不撤销外层保护");
            BaritoneOverrides.clear();
            check(allow.get() == original && !BaritoneOverrides.blockForcedBreak(), "停止还原玩家设置");
        }
    }

    private static ItemStack box(ItemStack... contents) {
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(contents)));
        return box;
    }

    private void check(boolean result, String scenario) {
        if (!result) throw new AssertionError(scenario);
        checks++;
    }
}
