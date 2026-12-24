package com.alonediamond.playercontrolpp.feature.automaterial.restock;

import com.alonediamond.playercontrolpp.config.choice.BuildLayerMode;
import com.alonediamond.playercontrolpp.config.choice.BuildMatchMode;
import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.integration.BaritoneIntegration;
import com.alonediamond.playercontrolpp.integration.LitematicaIntegration.SelectionBounds;
import com.alonediamond.playercontrolpp.integration.LitematicaIntegration;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

/** 逐层建造与世界确认；每 tick 有界扫描，未加载区块始终不能作为建完的证据。 */
final class LayerBuildController {
    enum Result { ACTIVE, ADVANCED, COMPLETE, CHANGED, STOPPED, UNLOADED, START_FAILED }
    private static final int SCAN_BUDGET = 4096;
    private final LitematicaIntegration litematica = LitematicaIntegration.getInstance();
    private final BaritoneIntegration baritone = BaritoneIntegration.getInstance();
    private List<SelectionBounds> bounds = List.of();
    private BlockGetter schematic;
    private BuildLayerMode mode;
    private int y, region, x, z, ticks;
    private final LayerBuildRules.StableCompletion completion = new LayerBuildRules.StableCompletion();
    private final LongOpenHashSet visited = new LongOpenHashSet();
    private long scanHash;
    private Long blueprintHash;
    private boolean canAnalyze;
    private boolean unknown, missing;
    private final Map<Item, Integer> scanningNeeds = new LinkedHashMap<>();
    private List<LitematicaIntegration.MaterialEntry> lastNeeds = List.of();
    private boolean active;
    private BuildMatchMode comparison;
    private boolean deferUnsupported;
    /** 初次扫描按层记录当时无法存活的位置。回补只提交记录过的坐标，不再整层重建。 */
    private final Map<Integer, Map<BlockPos, BlockState>> postponed = new LinkedHashMap<>();
    private Map<BlockPos, BlockState> repairing;
    private final Map<BlockPos, BlockState> skipped = new LinkedHashMap<>();
    private int unresolved;
    private int skippedThisScan;
    private boolean supportRestored;
    private boolean refreshedRepair;

    int unresolved() { return unresolved; }

    boolean isActive() { return active; }
    int layerY() { return y; }
    List<LitematicaIntegration.MaterialEntry> materialNeeds() { return lastNeeds; }
    boolean canAnalyze() { return canAnalyze; }

    boolean start() {
        reset();
        comparison = (BuildMatchMode) Configs.Restocks.BUILD_MATCH_MODE.getOptionListValue();
        deferUnsupported = Configs.Restocks.DEFER_UNSUPPORTED.getBooleanValue();
        mode = (BuildLayerMode) Configs.Restocks.BUILD_LAYER_MODE.getOptionListValue();
        OptionalInt layer = litematica.getSingleLayerY();
        bounds = List.copyOf(litematica.getPlacementRegionBounds(0));
        schematic = litematica.getSchematicWorld();
        if (mode == BuildLayerMode.OFF || layer.isEmpty() || bounds.isEmpty() || schematic == null) return false;
        y = layer.getAsInt();
        int minY = bounds.stream().mapToInt(box -> box.min().getY()).min().orElse(y);
        int maxY = bounds.stream().mapToInt(box -> box.max().getY()).max().orElse(y);
        if (y < minY || y > maxY) return false;
        final int initialY = y;
        if (bounds.stream().noneMatch(box -> initialY >= box.min().getY() && initialY <= box.max().getY())) {
            OptionalInt next = LayerBuildRules.nextLayer(bounds, y, mode == BuildLayerMode.UP ? 1 : -1);
            if (next.isEmpty() || !litematica.setSingleLayerY(next.getAsInt())) return false;
            y = next.getAsInt();
        }
        active = true;
        beginScan();
        // 已有完整蓝图建造也必须替换，否则它仍会越层。
        baritone.cancelPathing();
        return relaunch();
    }

    boolean relaunch() {
        skipped.clear();
        return active && baritone.startLitematicaLayerBuild(0, y, this::includeInSnapshot);
    }

    /** 只在客户端线程生成快照时读世界，Baritone 的异步路径线程只看到固定结果。 */
    private boolean includeInSnapshot(BlockPos pos, BlockState expected) {
        if (repairing != null && !expected.equals(repairing.get(pos))) return false;
        if (!deferUnsupported || expected.isAir()) return true;
        Minecraft mc = Minecraft.getInstance();
        if (loaded(mc, pos) && !comparison.matches(mc.level.getBlockState(pos), expected)
                && !expected.canSurvive(mc.level, pos) && neighborsLoaded(mc, pos)) {
            skipped.put(pos, expected);
            return false;
        }
        return true;
    }

    private static boolean loaded(Minecraft mc, BlockPos pos) {
        return mc.level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    private static boolean neighborsLoaded(Minecraft mc, BlockPos pos) {
        return loaded(mc, pos.north()) && loaded(mc, pos.south())
                && loaded(mc, pos.east()) && loaded(mc, pos.west());
    }

    private void inspect(Minecraft mc, BlockPos pos, BlockState expected) {
        if (expected.is(Blocks.STRUCTURE_VOID)) return;
        if (repairing != null && !repairing.containsKey(pos)) return;
        BlockState actual = mc.level.getBlockState(pos);
        if (comparison.matches(actual, expected)) return;
        if (deferUnsupported && !expected.isAir()
                && (skipped.containsKey(pos) || !expected.canSurvive(mc.level, pos))) {
            // 支撑可能在相邻区块，边界外的占位空气不能作为“缺少支撑”的证据。
            if (!neighborsLoaded(mc, pos)) {
                unknown = true;
                return;
            }
            // 同一回补层的其他方块可能刚补好支撑。等层内稳定再更新一次快照，避免连续重启。
            if (repairing != null && expected.canSurvive(mc.level, pos)) supportRestored = true;
            skipped.put(pos, expected);
            skippedThisScan++;
            return;
        }
        missing = true;
        Item item = expected.getBlock().asItem();
        if (item != Items.AIR) scanningNeeds.merge(item, 1, Integer::sum);
    }

    Result tick(Minecraft mc) {
        ticks++;
        if (!active || comparison != Configs.Restocks.BUILD_MATCH_MODE.getOptionListValue()
                || mode != Configs.Restocks.BUILD_LAYER_MODE.getOptionListValue()
                || deferUnsupported != Configs.Restocks.DEFER_UNSUPPORTED.getBooleanValue()
                || litematica.getSingleLayerY().orElse(Integer.MIN_VALUE) != y
                || litematica.getSchematicWorld() != schematic
                || !bounds.equals(litematica.getPlacementRegionBounds(0))) return Result.CHANGED;
        return scanLayer(mc);
    }

    private Result scanLayer(Minecraft mc) {
        int budget = SCAN_BUDGET;
        while (region < bounds.size() && budget-- > 0) {
            SelectionBounds box = bounds.get(region);
            if (y >= box.min().getY() && y <= box.max().getY()) {
                BlockPos pos = new BlockPos(x, y, z);
                if (!visited.add(pos.asLong())) {
                    advancePosition(box);
                    continue;
                }
                if (!loaded(mc, pos) || !litematica.isSchematicChunkLoaded(pos)) unknown = true;
                else {
                    BlockState expected = schematic.getBlockState(pos);
                    scanHash += pos.asLong() ^ ((long) expected.hashCode() * 0x9E3779B9L);
                    if (repairing != null && repairing.containsKey(pos) && !expected.equals(repairing.get(pos))) {
                        return Result.CHANGED;
                    }
                    inspect(mc, pos, expected);
                }
            }
            advancePosition(box);
        }
        return region < bounds.size() ? Result.ACTIVE : finishScan();
    }

    private Result finishScan() {
        // beginScan 会清空本轮判断，须先保留完整扫描得出的结论。
        boolean refreshRepair = supportRestored && !refreshedRepair;
        int deferredCount = skippedThisScan;
        boolean wasUnknown = unknown;
        boolean wasMissing = missing;
        if (!wasUnknown) {
            if (blueprintHash != null && blueprintHash != scanHash) return Result.CHANGED;
            blueprintHash = scanHash;
        }
        lastNeeds = scanningNeeds.entrySet().stream().map(entry -> new LitematicaIntegration.MaterialEntry(
                new ItemStack(entry.getKey()), entry.getValue(), 0, false)).toList();
        canAnalyze = !wasUnknown && wasMissing;
        beginScan();
        boolean complete = completion.confirm(ticks, wasUnknown, wasMissing,
                Configs.Restocks.BUILD_LAYER_STABLE_TICKS.getIntegerValue());
        if (wasUnknown) return Result.UNLOADED;
        if (wasMissing) return baritone.isBuilderActive() ? Result.ACTIVE : Result.STOPPED;
        if (!complete) return Result.ACTIVE;
        if (refreshRepair) {
            refreshedRepair = true;
            completion.reset();
            baritone.cancelPathing();
            return relaunch() ? Result.ADVANCED : Result.START_FAILED;
        }
        return advanceLayer(deferredCount);
    }

    private Result advanceLayer(int deferredCount) {
        OptionalInt nextLayer = OptionalInt.empty();
        if (repairing == null) {
            if (deferredCount > 0) postponed.put(y, Map.copyOf(skipped));
            nextLayer = LayerBuildRules.nextLayer(bounds, y, mode == BuildLayerMode.UP ? 1 : -1);
        } else {
            unresolved += deferredCount;
        }
        if (nextLayer.isEmpty()) {
            if (postponed.isEmpty()) {
                active = false;
                return Result.COMPLETE;
            }
            int first = postponed.keySet().iterator().next();
            repairing = postponed.remove(first);
            refreshedRepair = false;
            nextLayer = OptionalInt.of(first);
        }
        int next = nextLayer.getAsInt();
        baritone.cancelPathing();
        if (!litematica.setSingleLayerY(next)) return Result.CHANGED;
        y = next;
        completion.reset();
        blueprintHash = null;
        canAnalyze = false;
        lastNeeds = List.of();
        beginScan();
        return relaunch() ? Result.ADVANCED : Result.START_FAILED;
    }

    private void advancePosition(SelectionBounds box) {
        if (++x > box.max().getX()) {
            x = box.min().getX();
            if (++z > box.max().getZ()) {
                region++;
                prepareRegion();
            }
        }
    }

    private void beginScan() {
        region = 0;
        skippedThisScan = 0;
        supportRestored = false;
        unknown = false;
        missing = false;
        scanningNeeds.clear();
        visited.clear();
        scanHash = 0;
        prepareRegion();
    }

    private void prepareRegion() {
        // 不在当前Y的子区无需逐格扫描。
        while (region < bounds.size() && (y < bounds.get(region).min().getY() || y > bounds.get(region).max().getY())) region++;
        if (region < bounds.size()) {
            x = bounds.get(region).min().getX();
            z = bounds.get(region).min().getZ();
        }
    }

    void reset() {
        active = false;
        bounds = List.of();
        postponed.clear();
        skipped.clear();
        repairing = null;
        unresolved = 0;
        schematic = null;
        completion.reset();
        blueprintHash = null;
        canAnalyze = false;
        ticks = 0;
        lastNeeds = List.of();
    }
}
