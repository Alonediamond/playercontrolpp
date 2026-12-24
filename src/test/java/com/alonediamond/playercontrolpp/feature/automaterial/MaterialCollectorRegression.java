package com.alonediamond.playercontrolpp.feature.automaterial;

import com.alonediamond.playercontrolpp.compat.CraftingRecipesRegression;
import com.alonediamond.playercontrolpp.config.ConfigRegistrationRegression;
import com.alonediamond.playercontrolpp.config.SecondsConfigOptionRegression;
import com.alonediamond.playercontrolpp.feature.automaterial.container.ContainerMaterialCollector;
import com.alonediamond.playercontrolpp.feature.automaterial.container.StorageRegression;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.CraftBatchActionsRegression;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.RawMaterialPlanRegression;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.RecipeAllocationRegression;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.StonecutterBatchRegression;
import com.alonediamond.playercontrolpp.feature.automaterial.manual.ManualMaterialQueueRegression;
import com.alonediamond.playercontrolpp.feature.automaterial.manual.ManualRawMaterialPlanRegression;
import com.alonediamond.playercontrolpp.feature.automaterial.material.MaterialItemEntry;
import com.alonediamond.playercontrolpp.feature.automaterial.mining.MiningAttemptRegression;
import com.alonediamond.playercontrolpp.feature.automaterial.mining.MiningSnapshotSearchRegression;
import com.alonediamond.playercontrolpp.feature.automaterial.restock.LayerBuildControllerRegression;
import com.alonediamond.playercontrolpp.feature.automaterial.restock.RestockCycleRegression;
import com.alonediamond.playercontrolpp.feature.automaterial.shulker.RecoveryRegression;
import com.alonediamond.playercontrolpp.feature.automaterial.solver.SupplySolverRegression;
import com.alonediamond.playercontrolpp.gui.ConfigSearchRegression;
import com.alonediamond.playercontrolpp.inventory.shulker.ShulkerStorageCapacityRegression;
import com.alonediamond.playercontrolpp.util.ModLogRegression;

import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 使用真实物品组件验证取物规则，不需要启动游戏窗口或服务器。 */
public final class MaterialCollectorRegression {
    private static int checks;

    public static void main(String[] args) throws IOException {
        bootstrapItems();
        checkRemainderSlots();
        checkBoxSelection();
        runFeatureRegressions();
        System.out.println("Material collector regression: " + checks + " checks passed");
    }

    private static void bootstrapItems() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        //#if MC >= 260000
        //#if MC >= 260300
        //$$ HolderLookup.Provider registries = VanillaRegistries.createWorldLookup();
        //#else
        HolderLookup.Provider registries = VanillaRegistries.createLookup();
        //#endif
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(registries).forEach(p -> p.apply());
        //#endif
    }

    private static void checkBoxSelection() {
        Item stone = Items.STONE;
        ItemStack full = box(stone, 27, 64);
        check(ContainerMaterialCollector.isFullBox(full, stone), "满盒石头");
        check(!ContainerMaterialCollector.isFullBox(box(stone, 26, 64), stone), "26 组不算满盒");
        check(!ContainerMaterialCollector.isFullBox(box(stone, 27, 63), stone), "27 格未堆满不算满盒");
        check(ContainerMaterialCollector.isFullBox(box(Items.ENDER_PEARL, 27, 16), Items.ENDER_PEARL), "16 堆叠上限");
        List<ItemStack> mixed = new ArrayList<>();
        for (int i = 0; i < 26; i++) mixed.add(new ItemStack(stone, 64));
        mixed.add(new ItemStack(Items.DIRT, 64));
        ItemStack mixedBox = new ItemStack(Items.SHULKER_BOX);
        mixedBox.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(mixed));
        check(!ContainerMaterialCollector.isFullBox(mixedBox, stone), "杂盒不能按满盒搬走");
        Slot loose = slot(new ItemStack(stone, 64));
        Slot fullSlot = slot(full);
        ContainerMaterialCollector.Selection result = select(stone, 900, 0, List.of(loose, fullSlot), 864, false);
        check(result.slot() == fullSlot && result.amount() == 1 && !result.unpack(), "900 缺口允许拿一满盒超量");
        result = select(stone, 864, 0, List.of(fullSlot, loose), 864, false);
        check(result.slot() == loose, "等于阈值拿散装");
        result = select(stone, 900, 100, List.of(fullSlot, loose), 864, false);
        check(result.slot() == loose && result.amount() == 800, "实时扣除持有量后判阈值");
        result = select(stone, 900, 1728, List.of(fullSlot, loose), 864, true);
        check(result == null, "超量拿盒后不得再取散装或杂盒");
        result = select(stone, 65, 64, List.of(loose), 864, false);
        check(result.amount() == 1, "散装只补一个");
        check(select(stone, 900, 0, List.of(slot(mixedBox)), 864, false) == null, "关闭识别不借杂盒");
        result = select(stone, 900, 0, List.of(slot(mixedBox)), 864, true);
        check(result.unpack(), "超过阈值但没有满盒时仍可借杂盒取料");
        List<MaterialItemEntry> needs = List.of(new MaterialItemEntry(stone, 64, 64), new MaterialItemEntry(Items.DIRT, 900, 64));
        Slot dirtBox = slot(box(Items.DIRT, 27, 64));
        result = ContainerMaterialCollector.select(needs, item -> 0, List.of(loose, dirtBox), s -> true, 864, false);
        check(result.slot() == dirtBox, "同一容器其他缺失材料也按满盒优先");
        check(ContainerMaterialCollector.select(needs, item -> 0, List.of(loose), s -> false, 864, true) == null, "不可操作槽位被排除");
        checkBoundLooseSelection(stone, loose, fullSlot, dirtBox);
    }

    private static void runFeatureRegressions() throws IOException {
        checks += TransferSessionRegression.run();
        checks += SharedAutomationRegression.run();
        checks += ScopedBlockMarksRegression.run();
        checks += StorageRegression.run();
        checks += RecoveryRegression.run();
        checks += RawMaterialPlanRegression.run();
        checks += CraftBatchActionsRegression.run();
        checks += CachedLooseStockRegression.run();
        checks += ModLogRegression.run();
        checks += ManualMaterialQueueRegression.run();
        checks += RecipeAllocationRegression.run();
        checks += StonecutterBatchRegression.run();
        checks += SupplySolverRegression.run();
        checks += CraftingRecipesRegression.run();
        checks += LayerBuildControllerRegression.run();
        checks += RestockCycleRegression.run();
        checks += SecondsConfigOptionRegression.run();
        checks += ConfigRegistrationRegression.run();
        checks += ConfigSearchRegression.run();
        checks += ShulkerStorageCapacityRegression.run();
        checks += MiningSnapshotSearchRegression.run();
        checks += MiningAttemptRegression.run();
        checks += ManualRawMaterialPlanRegression.run();
        checks += CraftingRecipesRegression.runVanillaPistons();
    }

    private static void checkBoundLooseSelection(Item stone, Slot loose, Slot fullBox, Slot dirtBox) {
        ItemStack renamed = new ItemStack(stone, 8);
        renamed.set(DataComponents.CUSTOM_NAME, Component.literal("keep"));
        Slot dirt = slot(new ItemStack(Items.DIRT, 5));
        Slot unrelated = slot(new ItemStack(Items.COBBLESTONE, 32));
        List<Slot> slots = List.of(slot(renamed), fullBox, dirtBox, dirt, unrelated, loose);

        ContainerMaterialCollector.Selection result = ContainerMaterialCollector.selectBoundLoose(Map.of(stone, 3), slots, s -> true);
        check(result != null && result.slot() == loose && result.amount() == 3 && !result.unpack(),
                "绑定货源只取本步所需的默认组件散装");
        result = ContainerMaterialCollector.selectBoundLoose(Map.of(stone, 70), slots, s -> true);
        check(result != null && result.slot() == loose && result.amount() == 64, "绑定货源点击额度以来源堆叠封顶");
        check(ContainerMaterialCollector.selectBoundLoose(Map.of(stone, 3), slots, s -> s != loose) == null,
                "绑定货源无可取散装时不尝试命名堆、满盒或其他物品");
        check(ContainerMaterialCollector.selectBoundLoose(Map.of(), slots, s -> true) == null,
                "绑定货源用光本步额度时不再点击");
        result = ContainerMaterialCollector.selectBoundLoose(Map.of(stone, 0, Items.DIRT, 2), slots, s -> true);
        check(result != null && result.slot() == dirt && result.amount() == 2 && !result.unpack(),
                "同一箱补完石头后继续按额度拿泥土，不顺取其他物品或泥土盒");
    }

    private static ContainerMaterialCollector.Selection select(Item item, int total, int held,
                                                               List<Slot> slots, int threshold, boolean mixed) {
        MaterialItemEntry target = new MaterialItemEntry(item, total, item.getDefaultMaxStackSize());
        return ContainerMaterialCollector.select(List.of(target), ignored -> held, slots, slot -> true, threshold, mixed);
    }

    private static void checkRemainderSlots() {
        Slot oak = slot(new ItemStack(Items.OAK_PLANKS, 64));
        Slot birch = slot(new ItemStack(Items.BIRCH_PLANKS, 64));
        List<MaterialItemEntry> goals = List.of(new MaterialItemEntry(Items.OAK_PLANKS, 50), new MaterialItemEntry(Items.BIRCH_PLANKS, 20));
        ContainerMaterialCollector.Selection first = ContainerMaterialCollector.select(goals, i -> 0, List.of(oak, birch),
                s -> true, 1000, false, item -> item == Items.OAK_PLANKS ? 3 : Integer.MAX_VALUE);
        check(first != null && first.slot() == oak && first.amount() == 3, "普通查箱回退也只能拿三块橡木余量");
        ContainerMaterialCollector.Selection next = ContainerMaterialCollector.select(goals, i -> 0, List.of(oak, birch),
                s -> true, 1000, false, item -> item == Items.OAK_PLANKS ? 0 : Integer.MAX_VALUE);
        check(next != null && next.slot() == birch && next.amount() == 20, "橡木额度耗尽仍能取同箱的白桦");
    }

    private static Slot slot(ItemStack stack) { return new Slot(new SimpleContainer(stack), 0, 0, 0); }

    private static ItemStack box(Item item, int slots, int count) {
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        List<ItemStack> contents = new ArrayList<>();
        for (int i = 0; i < slots; i++) contents.add(new ItemStack(item, count));
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(contents));
        return box;
    }

    private static void check(boolean ok, String scenario) {
        if (!ok) throw new AssertionError(scenario);
        checks++;
    }
}
