package com.alonediamond.playercontrolpp.feature;

import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.config.Configs.BaritoneSettings;
import com.alonediamond.playercontrolpp.config.HighlightSettings;
import com.alonediamond.playercontrolpp.feature.automaterial.MarkDirectory.Category;
import com.alonediamond.playercontrolpp.feature.automaterial.container.GatherMarks;
import com.alonediamond.playercontrolpp.render.BoxStyle;
import com.alonediamond.playercontrolpp.render.WorldBoxRenderer;
import fi.dy.masa.malilib.config.options.ConfigColor;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 在客户端 tick 选择坐标，渲染时只提交已筛选的批次。高亮不占用其他自动化功能的互斥状态。 */
public final class ContainerHighlightFeature implements ClientFeature {
    private static final ContainerHighlightFeature INSTANCE = new ContainerHighlightFeature();
    private static final int CACHE_REFRESH_TICKS = 5; // 大型选区每四分之一秒刷新范围，新开箱立即移除
    private final MarkHighlights marks = new MarkHighlights();
    private final Set<BlockPos> pending = new LinkedHashSet<>();
    private final Set<BlockPos> opening = new LinkedHashSet<>();
    private final Set<BlockPos> failed = new LinkedHashSet<>();
    private List<BlockPos> failures = List.of();
    private int failureTicks;
    private int cacheRefresh;
    private BlockPos gatherTarget;
    private int gatherTicks;
    private boolean showTarget;

    private ContainerHighlightFeature() {}

    public static ContainerHighlightFeature getInstance() { return INSTANCE; }
    public boolean isPreviewing(Category category) { return marks.showing(category); }
    public void togglePreview(Category category) { marks.toggle(category); }

    public static int configuredTicks() {
        return Configs.CacheNearbySettings.UNCACHED_HIGHLIGHT_TICKS.getIntegerValue();
    }

    void cacheFinished(Collection<BlockPos> positions) {
        clearCache();
        if (!positions.isEmpty() && configuredTicks() > 0) {
            failures = List.copyOf(positions);
            failureTicks = configuredTicks();
        }
    }

    void clearCache() {
        pending.clear();
        opening.clear();
        failed.clear();
        failures = List.of();
        failureTicks = cacheRefresh = 0;
    }

    /** 任务先于本功能 tick。当前 tick 保留一次，之后只有访问结束的余留时间。 */
    public void setGatherTarget(BlockPos pos) {
        if (pos == null) return;
        gatherTarget = pos.immutable();
        gatherTicks = 1 + BaritoneSettings.TARGET_LINGER_TICKS.getIntegerValue();
    }

    public void clearGatherTarget() {
        gatherTarget = null;
        showTarget = false;
        gatherTicks = 0;
    }

    static boolean inRange(BlockPos origin, BlockPos pos, int range) {
        return range == 0 || origin.distSqr(pos) <= (long) range * range;
    }

    static boolean visible(Minecraft mc, BlockPos pos, int range) {
        return inRange(mc.player.blockPosition(), pos, range)
                && mc.level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    @Override
    public void onClientTick(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        marks.tick(mc);
        updateCache(mc);
        if (gatherTicks == 0) gatherTarget = null;
        else gatherTicks--;
        showTarget = gatherTarget != null && BaritoneSettings.GATHER_TARGET_HIGHLIGHT.getBooleanValue()
                && inRange(mc.player.blockPosition(), gatherTarget, HighlightSettings.TARGET_RANGE.getIntegerValue());
    }

    private void updateCache(Minecraft mc) {
        boolean active = SchematicSelectionContainerCacheFeature.isActive();
        if (!active && failureTicks == 0) {
            if (!failures.isEmpty()) clearCache();
            return;
        }
        int range = HighlightSettings.CACHE_RANGE.getIntegerValue();
        if (--cacheRefresh <= 0) {
            cacheRefresh = CACHE_REFRESH_TICKS;
            pending.clear();
            failed.clear();
            if (active && HighlightSettings.SHOW_PENDING.getBooleanValue()) {
                SchematicSelectionContainerCacheFeature.forEachPending(pos -> addChest(mc, pending, pos, range));
            }
            for (BlockPos pos : failures) addChest(mc, failed, pos, range);
        }
        if (failureTicks > 0) failureTicks--;
        opening.clear();
        BlockPos target = SchematicSelectionContainerCacheFeature.openingTarget();
        if (target != null) {
            addChest(mc, opening, target, range);
            pending.removeAll(opening);
        }
    }

    private static void addChest(Minecraft mc, Set<BlockPos> group, BlockPos pos, int range) {
        if (!visible(mc, pos, range)) return;
        group.add(pos);
        BlockPos other = GatherMarks.otherHalf(pos, mc.level.getBlockState(pos));
        if (other != null && visible(mc, other, range)) group.add(other);
    }

    @Override
    public void onWorldChange() {
        marks.clear();
        clearCache();
        clearGatherTarget();
    }

    public void renderWorld(WorldBoxRenderer renderer) {
        marks.render(renderer);
        if (HighlightSettings.SHOW_PENDING.getBooleanValue()) renderCache(renderer, pending, HighlightSettings.PENDING);
        if (HighlightSettings.SHOW_OPENING.getBooleanValue()) renderCache(renderer, opening, HighlightSettings.OPENING);
        renderCache(renderer, failed, HighlightSettings.FAILED);
        if (showTarget) {
            renderer.renderBoxes(List.of(gatherTarget), BoxStyle.of(BaritoneSettings.GATHER_TARGET_COLOR.getIntegerValue(),
                    BaritoneSettings.GATHER_TARGET_OPACITY.getIntegerValue(),
                    BaritoneSettings.HIGHLIGHT_THROUGH_WALLS.getBooleanValue()));
        }
    }

    private static void renderCache(WorldBoxRenderer renderer, Set<BlockPos> positions, ConfigColor color) {
        if (positions.isEmpty()) return;
        renderer.renderBoxes(positions, BoxStyle.of(color.getIntegerValue(),
                HighlightSettings.CACHE_OPACITY.getIntegerValue(), HighlightSettings.CACHE_THROUGH_WALLS.getBooleanValue()));
    }
}
