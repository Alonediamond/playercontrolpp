package com.alonediamond.playercontrolpp.feature.automaterial;

import com.alonediamond.playercontrolpp.compat.WorldMarkScope;
import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.config.HighlightSettings;
import com.alonediamond.playercontrolpp.feature.ClientFeature;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks.Availability;
import com.alonediamond.playercontrolpp.feature.automaterial.container.GatherMarks;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.CraftStationManager.Kind;
import com.alonediamond.playercontrolpp.feature.automaterial.restock.MarkedContainerManager;
import fi.dy.masa.malilib.config.options.ConfigColor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/** 所有标记的管理入口。名称只用于显示，绝不作为自动操作或删除的归属判据。 */
public final class MarkDirectory implements ClientFeature {
    public static final MarkDirectory INSTANCE = new MarkDirectory();

    public record Category(String label, ScopedBlockMarks marks, boolean togglable,
                           BiFunction<Level, BlockPos, Availability> check, ConfigColor color) {
        private Category(GatherMarks group, ConfigColor color) {
            this(group.label(), group.marks(), group != GatherMarks.BLACKLIST, group::availability, color);
        }
    }

    private static final MarkedContainerManager RESTOCK = MarkedContainerManager.getInstance();
    public static final List<Category> CATEGORIES = List.of(
            new Category(GatherMarks.BLACKLIST, HighlightSettings.BLACKLIST),
            new Category(GatherMarks.BOX_SUPPLY, HighlightSettings.SUPPLY),
            new Category(GatherMarks.DELIVERY, HighlightSettings.DELIVERY),
            new Category("crafting_tables", Kind.CRAFTING_TABLE.marks(), false, Kind.CRAFTING_TABLE::availability, HighlightSettings.CRAFTING_TABLE),
            new Category("stonecutters", Kind.STONECUTTER.marks(), false, Kind.STONECUTTER::availability, HighlightSettings.STONECUTTER),
            new Category("containers", RESTOCK.marks(), true, RESTOCK::availability, HighlightSettings.RESTOCK));

    private long recordedRevision = -1;

    private MarkDirectory() {}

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
