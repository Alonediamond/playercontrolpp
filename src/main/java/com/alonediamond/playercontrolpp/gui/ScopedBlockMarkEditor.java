package com.alonediamond.playercontrolpp.gui;

import com.alonediamond.playercontrolpp.compat.WorldMarkScope;
import com.alonediamond.playercontrolpp.feature.automaterial.MarkDirectory;
import com.alonediamond.playercontrolpp.feature.automaterial.MarkDirectory.Category;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks;
import com.alonediamond.playercontrolpp.feature.automaterial.container.GatherMarks;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks.Mark;
import com.google.common.collect.ImmutableList;
import fi.dy.masa.malilib.config.options.ConfigStringList;
import fi.dy.masa.malilib.gui.GuiStringListEdit;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.util.StringUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** 原编辑器会直接修改字符串列表，关闭时才把这份草稿写回进入界面时的世界。 */
final class ScopedBlockMarkEditor extends GuiStringListEdit {
    private final WorldMarksGui configScreen;
    private final WorldMarkScope openedIn;
    private final ScopedBlockMarks marks;
    private final WorldMarkScope scope;
    private final List<Mark> original;
    private final Category category;
    private final Predicate<BlockPos> verified;

    ScopedBlockMarkEditor(PlayerControlppConfigGui config, WorldMarksGui parent, Category category,
                          WorldMarkScope scope, Predicate<BlockPos> verified) {
        super(new ConfigStringList(category.marks().name(), ImmutableList.of()), config, null, parent);
        this.openedIn = WorldMarkScope.current(Minecraft.getInstance());
        this.configScreen = parent;
        this.category = category;
        this.marks = category.marks();
        this.scope = scope;
        this.original = marks.entries(scope);
        this.verified = verified;
        getConfig().setStrings(original.stream().map(Mark::coordinates).toList());
        String format = category.togglable() ? "container_format" : "station_format";
        if (marks == GatherMarks.BLACKLIST.marks()) format = "blacklist_format";
        if (!scope.equals(openedIn)) format = "offline_format";
        this.title = StringUtils.translate("playercontrolpp.gui.marks." + format);
    }

    @Override
    public void removed() {
        super.removed();
        List<String> rows = getConfig().getStrings();
        if (rows.equals(original.stream().map(Mark::coordinates).toList())) return;

        Minecraft mc = Minecraft.getInstance();
        if (!Objects.equals(openedIn, WorldMarkScope.current(mc)) || !original.equals(marks.entries(scope))) {
            configScreen.addMessage(MessageType.ERROR, "playercontrolpp.message.marks.editor_stale");
            return;
        }
        Map<BlockPos, Boolean> prior = original.stream().collect(Collectors.toMap(Mark::pos, Mark::enabled));
        boolean here = scope.equals(openedIn);
        Predicate<BlockPos> conflict = MarkDirectory.conflicts(scope, here ? mc.level : null, category.use());
        List<Mark> replacements = new ArrayList<>();
        for (String row : rows) {
            if (row.isBlank()) continue;
            Mark mark = ScopedBlockMarks.parseCoordinates(row, category.togglable());
            if (mark == null) {
                configScreen.addMessage(MessageType.ERROR, "playercontrolpp.message.marks.bad_coordinates", row);
                return;
            }
            if (!prior.containsKey(mark.pos()) && (!here || !verified.test(mark.pos()))) {
                configScreen.addMessage(MessageType.ERROR, "playercontrolpp.message.marks.unverified_block", row);
                return;
            }
            if (mark.enabled() && !prior.getOrDefault(mark.pos(), false) && conflict.test(mark.pos())) {
                configScreen.addMessage(MessageType.ERROR, "playercontrolpp.message.marks.conflict", row);
                return;
            }
            replacements.add(mark);
        }
        marks.replace(scope, replacements);
    }
}
