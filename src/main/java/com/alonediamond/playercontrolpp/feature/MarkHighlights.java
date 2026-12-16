package com.alonediamond.playercontrolpp.feature;

import com.alonediamond.playercontrolpp.compat.ScreenCompat;
import com.alonediamond.playercontrolpp.compat.WorldMarkScope;
import com.alonediamond.playercontrolpp.config.Configs.BaritoneSettings;
import com.alonediamond.playercontrolpp.config.HighlightSettings;
import com.alonediamond.playercontrolpp.feature.automaterial.MarkDirectory;
import com.alonediamond.playercontrolpp.feature.automaterial.MarkDirectory.Category;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks.Availability;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks.Mark;
import com.alonediamond.playercontrolpp.feature.automaterial.container.GatherMarks;
import com.alonediamond.playercontrolpp.render.BoxStyle;
import com.alonediamond.playercontrolpp.render.WorldBoxRenderer;
import fi.dy.masa.malilib.config.options.ConfigColor;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 按类别独立预览。只在标记发生修改时重新解析坐标，移动时只筛选已加载的附近方块。 */
final class MarkHighlights {
    private static final int REFRESH_TICKS = 10; // 位置、区块加载与方块类型每半秒复核
    private final Map<Category, Integer> previews = new HashMap<>();
    private final Map<Category, List<Mark>> entries = new HashMap<>();
    private final Map<ConfigColor, Set<BlockPos>> visible = new LinkedHashMap<>();
    private long revision = -1;
    private int refreshTicks;
    private boolean alwaysBlacklist;

    boolean showing(Category category) { return previews.containsKey(category); }

    void toggle(Category category) {
        if (previews.remove(category) == null) {
            int ticks = HighlightSettings.MARK_TICKS.getIntegerValue();
            previews.put(category, ticks == 0 ? -1 : ticks);
        }
        refreshTicks = 0;
    }

    void clear() {
        previews.clear();
        visible.clear();
        entries.clear();
        refreshTicks = 0;
    }

    void tick(Minecraft mc) {
        boolean persistent = BaritoneSettings.HIGHLIGHT_BLACKLIST.getBooleanValue();
        if (previews.isEmpty() && !persistent && !alwaysBlacklist) {
            // 手动关掉最后一类时也要撤掉上一帧的几何数据。
            visible.clear();
            return;
        }
        if (ScreenCompat.getScreen(mc) == null) {
            // 配置为 0 对应 -1，表示本世界常亮。玩家在管理页内陆续勾选多个类别时不消耗预览时间。
            if (previews.values().removeIf(ticks -> ticks == 0)) refreshTicks = 0;
            previews.replaceAll((category, ticks) -> ticks > 0 ? ticks - 1 : ticks);
        }
        if (--refreshTicks > 0 && revision == ScopedBlockMarks.revision() && persistent == alwaysBlacklist) return;
        alwaysBlacklist = persistent;
        refreshTicks = REFRESH_TICKS;
        visible.clear();
        if (revision != ScopedBlockMarks.revision()) {
            entries.clear();
            revision = ScopedBlockMarks.revision();
        }
        WorldMarkScope scope = WorldMarkScope.current(mc);
        if (scope == null) return;
        int range = HighlightSettings.MARK_RANGE.getIntegerValue();
        BlockPos origin = mc.player.blockPosition();
        for (Category category : MarkDirectory.CATEGORIES) {
            boolean preview = showing(category);
            if (!preview && !(persistent && category.marks() == GatherMarks.BLACKLIST.marks())) continue;
            List<Mark> marks = entries.computeIfAbsent(category, key -> key.marks().entries(scope));
            if (marks.isEmpty()) previews.remove(category);
            for (Mark mark : marks) {
                BlockPos pos = mark.pos();
                if (!ContainerHighlightFeature.inRange(origin, pos, range)) continue;
                Availability availability = category.check().apply(mc.level, pos);
                if (availability == Availability.UNLOADED || !mc.level.isInWorldBounds(pos)) continue;
                boolean valid = mark.enabled() && availability == Availability.VALID;
                if (!preview && !valid) continue;
                ConfigColor color = valid ? category.color() : HighlightSettings.INACTIVE;
                Set<BlockPos> group = visible.computeIfAbsent(color, key -> new LinkedHashSet<>());
                group.add(pos);
                if (availability != Availability.VALID) continue;
                BlockPos other = GatherMarks.otherHalf(pos, mc.level.getBlockState(pos));
                if (other != null && ContainerHighlightFeature.visible(mc, other, range)) group.add(other);
            }
        }
    }

    void render(WorldBoxRenderer renderer) {
        int opacity = HighlightSettings.MARK_OPACITY.getIntegerValue();
        if (opacity == 0) return;
        boolean through = HighlightSettings.MARK_THROUGH_WALLS.getBooleanValue();
        visible.forEach((color, positions) ->
                renderer.renderBoxes(positions, BoxStyle.of(color.getIntegerValue(), opacity, through)));
    }
}
