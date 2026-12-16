package com.alonediamond.playercontrolpp.feature.automaterial.container;

import com.alonediamond.playercontrolpp.feature.automaterial.GatherContext;
import com.alonediamond.playercontrolpp.feature.automaterial.material.MaterialItemEntry;
import com.alonediamond.playercontrolpp.integration.QuickShulkerIntegration;
import com.alonediamond.playercontrolpp.inventory.InventoryCounts;
import com.alonediamond.playercontrolpp.util.ItemUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

/** 一次投影备货或整条手工队列共用。已交付只抵清单，既不占用背包，也不能用于摆料。 */
public final class DeliveryLedger {
    private final Map<Item, Integer> delivered = new HashMap<>();
    private final List<ItemStack> privateBoxes = new ArrayList<>();
    private final Set<BlockPos> destinations = new HashSet<>();
    private final Set<BlockPos> destinationsView = Collections.unmodifiableSet(destinations);
    private InventoryCounts initial;

    public void begin(IntFunction<ItemStack> stackAt) {
        clear();
        beginBatch(stackAt, Set.of());
    }

    /** 换批时保留已交付数量与去向，但不能把两批之间新增的私人物品算成本批成果。 */
    public void beginBatch(IntFunction<ItemStack> stackAt, Set<Integer> borrowed) {
        privateBoxes.clear();
        initial = InventoryCounts.capture(stackAt, borrowed);
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = stackAt.apply(slot);
            if (ItemUtil.isShulkerBox(stack) && !ItemUtil.contentsOf(stack).isEmpty()) privateBoxes.add(stack.copy());
        }
    }

    public void clear() {
        initial = null;
        privateBoxes.clear();
        delivered.clear();
        destinations.clear();
    }

    public int delivered(Item item) { return delivered.getOrDefault(item, 0); }

    public int accounted(Item item, int physical) {
        return (int) Math.min(Integer.MAX_VALUE, (long) physical + delivered(item));
    }

    public Set<BlockPos> destinations() { return destinationsView; }

    public void confirm(Map<Item, Integer> amounts, BlockPos target, BlockPos otherHalf) {
        if (amounts.isEmpty()) return;
        destinations.add(target.immutable());
        if (otherHalf != null) destinations.add(otherHalf.immutable());
        amounts.forEach((item, amount) -> delivered.merge(item, amount, Math::addExact));
    }

    /** 已有的非空盒、命名盒和带自定义组件的盒子都留给玩家。 */
    public boolean usableBox(ItemStack box) {
        if (!QuickShulkerIntegration.isOpenableShulkerBox(box)) return false;
        ItemStack shell = box.copy();
        ItemStack ordinary = new ItemStack(box.getItem());
        shell.remove(DataComponents.CONTAINER);
        ordinary.remove(DataComponents.CONTAINER);
        if (!ItemStack.isSameItemSameComponents(shell, ordinary)) return false;
        for (ItemStack original : privateBoxes) {
            if (ItemStack.isSameItemSameComponents(original, box)) return false;
        }
        return true;
    }

    public static boolean plainMaterial(ItemStack stack) {
        return ItemUtil.isPlainLoose(stack) && !stack.isDamageableItem();
    }

    public int available(Item item, int total, int physical) {
        if (initial == null) return 0;
        // 原始库存按数量保留，即使整理时同种堆栈合并、换槽也不能扩大交付量。
        return Math.max(0, Math.min(physical, total - delivered(item)) - initial.owned(item));
    }

    public Map<Item, Integer> allowances(GatherContext ctx, InventoryCounts owned) {
        Map<Item, Integer> amounts = new HashMap<>();
        for (MaterialItemEntry target : ctx.requirements.entries()) {
            int available = available(target.item, target.neededCount, owned.owned(target.item));
            if (available > 0) amounts.put(target.item, available);
        }
        return amounts;
    }

    /** 整盒必须逐项都能交付；重复堆先合计，再和额度比较。 */
    public Map<Item, Integer> boxContents(ItemStack box, Map<Item, Integer> allowances, InventoryCounts owned) {
        if (!usableBox(box)) return Map.of();
        Map<Item, Integer> amounts = new HashMap<>();
        for (ItemStack stack : ItemUtil.contentsOf(box)) {
            if (!plainMaterial(stack)) return Map.of();
            amounts.merge(stack.getItem(), stack.getCount(), Math::addExact);
        }
        for (Map.Entry<Item, Integer> entry : amounts.entrySet()) {
            Item item = entry.getKey();
            int limit = allowances.getOrDefault(item, 0);
            if (limit <= 0) return Map.of();
            if (entry.getValue() > limit) {
                // 原有整盒优先规则允许按缺口拿一整满盒。可全部存入，但多出的部分不能虚增下一轮可用原料。
                if (!ContainerMaterialCollector.isFullBox(box, item)
                        || owned.owned(item) - initial.owned(item) < entry.getValue()) return Map.of();
                entry.setValue(limit);
            }
        }
        return Map.copyOf(amounts);
    }
}
