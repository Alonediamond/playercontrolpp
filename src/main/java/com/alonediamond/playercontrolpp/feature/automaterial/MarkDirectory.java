package com.alonediamond.playercontrolpp.feature.automaterial;

import com.alonediamond.playercontrolpp.compat.WorldMarkScope;
import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.config.HighlightSettings;
import com.alonediamond.playercontrolpp.feature.ClientFeature;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks.Availability;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks.Mark;
import com.alonediamond.playercontrolpp.feature.automaterial.container.GatherMarks;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.CraftStationManager.Kind;
import com.alonediamond.playercontrolpp.feature.automaterial.restock.MarkedContainerManager;
import com.alonediamond.playercontrolpp.util.MessageUtil;
import fi.dy.masa.malilib.config.options.ConfigColor;
import fi.dy.masa.malilib.util.StringUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/** 所有标记的管理入口。名称只用于显示，绝不作为自动操作或删除的归属判据。 */
public final class MarkDirectory implements ClientFeature {
    public static final MarkDirectory INSTANCE = new MarkDirectory();

    public enum Use {
        SOURCE, NO_WITHDRAWAL, STATION;

        boolean conflictsWith(Use other) {
            return this != STATION && other != STATION && this != other;
        }
    }

    public record Category(String label, ScopedBlockMarks marks, boolean togglable, Use use,
                           BiFunction<Level, BlockPos, Availability> check, ConfigColor color) {
        private Category(GatherMarks group, ConfigColor color) {
            this(group.label(), group.marks(), group != GatherMarks.BLACKLIST,
                    group.use(), group::availability, color);
        }

        private Category(String label, Kind station, ConfigColor color) {
            this(label, station.marks(), false, Use.STATION, station::availability, color);
        }
    }

    private static final MarkedContainerManager RESTOCK = MarkedContainerManager.getInstance();
    public static final List<Category> CATEGORIES = List.of(
            new Category(GatherMarks.BLACKLIST, HighlightSettings.BLACKLIST),
            new Category(GatherMarks.BOX_SUPPLY, HighlightSettings.SUPPLY),
            new Category(GatherMarks.DELIVERY, HighlightSettings.DELIVERY),
            new Category("crafting_tables", Kind.CRAFTING_TABLE, HighlightSettings.CRAFTING_TABLE),
            new Category("stonecutters", Kind.STONECUTTER, HighlightSettings.STONECUTTER),
            new Category("containers", RESTOCK.marks(), true, Use.SOURCE, RESTOCK::availability, HighlightSettings.RESTOCK));

    private long recordedRevision = -1;

    private MarkDirectory() {}

    /** 每次批量编辑只解析一次对立类别。离线编辑只能核对坐标，不能借当前世界推断双箱。 */
    public static Predicate<BlockPos> conflicts(WorldMarkScope scope, Level level, Use use) {
        Set<BlockPos> incompatible = new HashSet<>();
        for (Category category : CATEGORIES) {
            if (!use.conflictsWith(category.use())) continue;
            for (Mark mark : category.marks().entries(scope)) {
                if (mark.enabled()) incompatible.add(mark.pos());
            }
        }
        if (level == null) return incompatible::contains;
        return pos -> GatherMarks.matches(level, pos, incompatible);
    }

    public static boolean rejectConflict(Minecraft mc, WorldMarkScope scope, Use use, BlockPos pos) {
        if (!conflicts(scope, mc.level, use).test(pos)) return false;
        MessageUtil.sendActionBar(mc, "playercontrolpp.message.marks.conflict", pos.toShortString());
        return true;
    }

    /** 管理页仅添加。重复点击不删除标记，也不改变玩家手动停用的条目。 */
    public static void addTarget(Minecraft mc, WorldMarkScope selected, Category category) {
        if (mc.player == null || mc.player.isDeadOrDying() || !selected.equals(WorldMarkScope.current(mc))) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.marks.editor_stale");
            return;
        }
        String name = StringUtils.translate("playercontrolpp.gui.marks." + category.label());
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || category.check().apply(mc.level, hit.getBlockPos()) != Availability.VALID) {
            MessageUtil.sendActionBar(mc, "playercontrolpp.message.marks.invalid_target", name);
            return;
        }
        BlockPos pos = hit.getBlockPos();
        BlockPos other = GatherMarks.otherHalf(pos, mc.level.getBlockState(pos));
        for (Mark mark : category.marks().entries(selected)) {
            if (mark.pos().equals(pos) || mark.pos().equals(other)) {
                MessageUtil.sendActionBar(mc, "playercontrolpp.message.marks.exists", name, mark.coordinates());
                return;
            }
        }
        if (rejectConflict(mc, selected, category.use(), pos)) return;
        category.marks().add(selected, pos);
        MessageUtil.sendActionBar(mc, "playercontrolpp.message.marks.added", name, pos.toShortString());
    }

    public static List<WorldMarkScope> scopes(WorldMarkScope current) {
        Set<WorldMarkScope> all = new LinkedHashSet<>();
        if (current != null) all.add(current);
        for (Category category : CATEGORIES) all.addAll(category.marks().scopes());
        return List.copyOf(all);
    }

    public static int count(WorldMarkScope scope) {
        return CATEGORIES.stream().mapToInt(category -> category.marks().entries(scope).size()).sum();
    }

    public static void delete(WorldMarkScope scope, boolean allDimensions) {
        Predicate<WorldMarkScope> selected = allDimensions
                ? candidate -> scope.world().equals(candidate.world()) : scope::equals;
        for (Category category : CATEGORIES) category.marks().forget(selected);
        if (scopes(null).stream().noneMatch(candidate -> candidate.world().equals(scope.world()))) {
            setLabel(scope.world(), "");
        }
        Configs.saveToFile();
    }

    public static String label(UUID world) {
        String prefix = world + " ";
        for (String row : Configs.BaritoneSettings.MARK_WORLD_NAMES.getStrings()) {
            if (row.startsWith(prefix)) return row.substring(prefix.length());
        }
        return "";
    }

    private static void setLabel(UUID world, String name) {
        List<String> rows = new ArrayList<>(Configs.BaritoneSettings.MARK_WORLD_NAMES.getStrings());
        rows.removeIf(row -> row.startsWith(world + " "));
        if (!name.isBlank()) rows.add(world + " " + name);
        Configs.BaritoneSettings.MARK_WORLD_NAMES.setStrings(rows);
    }

    @Override
    public void onClientTick(Minecraft mc) {
        if (recordedRevision == ScopedBlockMarks.revision()) return;
        WorldMarkScope current = WorldMarkScope.current(mc);
        if (current == null) return;
        recordedRevision = ScopedBlockMarks.revision();
        // 旧版只有不可逆 UUID。重访有标记的世界时补显示名，不保存单人绝对路径或服务器地址。
        if (scopes(null).stream().noneMatch(scope -> scope.world().equals(current.world()))) return;
        String name = displayName(mc);
        if (!name.isBlank() && !name.equals(label(current.world()))) {
            setLabel(current.world(), name);
            Configs.saveToFile();
        }
    }

    public static String displayName(Minecraft mc) {
        IntegratedServer local = mc.getSingleplayerServer();
        if (local != null) return local.getWorldData().getLevelName();
        ServerData server = mc.getCurrentServer();
        return server == null || server.name == null ? "" : server.name;
    }

    @Override
    public void onWorldChange() { recordedRevision = -1; }
}
