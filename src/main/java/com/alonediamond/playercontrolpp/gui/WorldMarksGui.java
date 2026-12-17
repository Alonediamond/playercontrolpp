package com.alonediamond.playercontrolpp.gui;

import com.alonediamond.playercontrolpp.compat.ScreenCompat;
import com.alonediamond.playercontrolpp.compat.WorldMarkScope;
import com.alonediamond.playercontrolpp.feature.ContainerHighlightFeature;
import com.alonediamond.playercontrolpp.feature.automaterial.MarkDirectory;
import com.alonediamond.playercontrolpp.feature.automaterial.MarkDirectory.Category;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks;
import com.alonediamond.playercontrolpp.feature.automaterial.ScopedBlockMarks.Availability;
import com.alonediamond.playercontrolpp.feature.automaterial.container.BlacklistSelection;
import com.alonediamond.playercontrolpp.feature.automaterial.container.GatherMarks;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.util.StringUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** 交给 malilib 分发鼠标和键盘事件，兼容 GLFW、事件对象与 SDL 三种入口。 */
final class WorldMarksGui extends GuiBase {
    private static final int ROW_HEIGHT = 22;
    private static final int MARGIN = 10;
    private final PlayerControlppConfigGui config;
    private WorldMarkScope selected;
    private WorldMarkScope currentScope;
    private int page;
    private boolean confirming;
    private boolean wholeWorld;
    private long confirmedRevision;

    WorldMarksGui(PlayerControlppConfigGui config) {
        this.config = config;
        setParent(config);
        this.title = text("title");
    }

    private static String text(String key, Object... args) {
        return StringUtils.translate("playercontrolpp.gui.marks." + key, args);
    }

    @Override
    public void initGui() {
        super.initGui();
        currentScope = WorldMarkScope.current(Minecraft.getInstance());
        if (selected == null) showDirectory(currentScope);
        else if (confirming) showConfirmation();
        else showCategories(currentScope);
    }

    private void showDirectory(WorldMarkScope current) {
        List<WorldMarkScope> scopes = new ArrayList<>(MarkDirectory.scopes(current));
        scopes.sort(Comparator.comparing((WorldMarkScope scope) -> !scope.equals(current))
                .thenComparing(this::displayName).thenComparing(WorldMarkScope::dimension));
        int rows = Math.max(1, (height - 66) / ROW_HEIGHT);
        int last = Math.max(0, (scopes.size() - 1) / rows);
        page = Math.min(page, last);
        if (scopes.isEmpty()) addLabel(MARGIN, 35, width - 20, 16, 0xFFBBBBBB, text("empty"));
        int top = 26;
        for (WorldMarkScope scope : scopes.subList(page * rows, Math.min(scopes.size(), (page + 1) * rows))) {
            String prefix = scope.equals(current) ? text("here") + " " : "";
            String label = prefix + displayName(scope) + "  /  " + scope.dimension() + "  (" + MarkDirectory.count(scope) + ")";
            button(MARGIN, top, width - 20, label, () -> {
                selected = scope;
                initGui();
            });
            top += ROW_HEIGHT;
        }
        int bottom = height - 28;
        button(MARGIN, bottom, 26, "<", () -> switchPage(-1)).setEnabled(page > 0);
        addLabel(44, bottom + 5, 60, 14, 0xFFDDDDDD, (page + 1) + " / " + (last + 1));
        button(104, bottom, 26, ">", () -> switchPage(1)).setEnabled(page < last);
        button(width - 90, bottom, 80, text("back"), () -> ScreenCompat.setScreen(Minecraft.getInstance(), config));
    }

    private void switchPage(int step) {
        page += step;
        initGui();
    }

    private String displayName(WorldMarkScope scope) {
        String id = scope.world().toString().substring(0, 8);
        String name = MarkDirectory.label(scope.world());
        if (name.isBlank() && scope.equals(currentScope)) {
            name = MarkDirectory.displayName(Minecraft.getInstance());
        }
        return name.isBlank() ? "#" + id : name + "  #" + id;
    }

    private void showCategories(WorldMarkScope current) {
        boolean here = selected.equals(current);
        heading(displayName(selected) + "  /  " + selected.dimension());
        int column = (width - 24) / 2;
        ContainerHighlightFeature highlights = ContainerHighlightFeature.getInstance();
        int row = 42;
        int available = width - 41;
        int toggleWidth = Math.min(available / 3, Math.max(getStringWidth(text("hide_all")),
                getStringWidth(text("show_all"))) + 16);
        int addWidth = Math.min(available / 3, getStringWidth(text("add_target")) + 16);
        int toggleX = width - MARGIN - toggleWidth;
        int addX = toggleX - 4 - addWidth;
        for (Category category : MarkDirectory.CATEGORIES) {
            int size = category.marks().entries(selected).size();
            String name = text(category.label());
            boolean showing = here && highlights.isPreviewing(category);
            addLabel(MARGIN, row + 6, 12, 12, 0xFF000000 | category.color().getIntegerValue(), "■");
            button(MARGIN + 13, row, available - toggleWidth - addWidth, name + "  (" + size + ")",
                    () -> edit(category)).setEnabled(here || size > 0);
            button(addX, row, addWidth, text("add_target"), () -> addTarget(category)).setEnabled(here);
            ButtonGeneric toggle = button(toggleX, row, toggleWidth,
                    text(showing ? "hide_all" : "show_all"), () -> {
                        if (!selected.equals(WorldMarkScope.current(Minecraft.getInstance()))) return;
                        highlights.togglePreview(category);
                        initGui();
                    });
            toggle.setEnabled(here && (size > 0 || showing));
            toggle.setHoverStrings(here ? text("preview_hint", name) : text("preview_offline"));
            row += ROW_HEIGHT;
        }
        button(MARGIN, row + 2, column, text("selection"), () -> {
            Minecraft mc = Minecraft.getInstance();
            if (!selected.equals(WorldMarkScope.current(mc))) return;
            ScreenCompat.setScreen(mc, null);
            BlacklistSelection.INSTANCE.start(mc);
        }).setEnabled(here);
        button(14 + column, row + 2, column, text("import_legacy"), this::importLegacy).setEnabled(here);
        int bottom = height - 28;
        int third = (width - 28) / 3;
        button(MARGIN, bottom, third, text("delete_dimension"), () -> confirm(false));
        button(14 + third, bottom, third, text("delete_world"), () -> confirm(true));
        button(18 + 2 * third, bottom, third, text("back"), this::back);
    }

    private void addTarget(Category category) {
        Minecraft mc = Minecraft.getInstance();
        if (!selected.equals(WorldMarkScope.current(mc))) {
            addMessage(MessageType.ERROR, "playercontrolpp.message.marks.editor_stale");
            return;
        }
        ScreenCompat.setScreen(mc, null);
        MarkDirectory.addTarget(mc, selected, category);
    }

    private void edit(Category category) {
        Minecraft mc = Minecraft.getInstance();
        ScreenCompat.setScreen(mc, new ScopedBlockMarkEditor(config, this, category, selected,
                pos -> category.marks() == GatherMarks.BLACKLIST.marks()
                        ? mc.level.isInWorldBounds(pos) : category.check().apply(mc.level, pos) == Availability.VALID));
    }

    private void importLegacy() {
        Minecraft mc = Minecraft.getInstance();
        if (!selected.equals(WorldMarkScope.current(mc))) return;
        int imported = 0;
        for (Category category : MarkDirectory.CATEGORIES) {
            Predicate<BlockPos> conflict = MarkDirectory.conflicts(selected, mc.level, category.use());
            imported += category.marks().importLegacy(selected,
                    pos -> category.check().apply(mc.level, pos) == Availability.VALID && !conflict.test(pos));
        }
        addMessage(MessageType.INFO, "playercontrolpp.message.marks.imported", imported);
        initGui();
    }

    private void confirm(boolean all) {
        confirming = true;
        wholeWorld = all;
        confirmedRevision = ScopedBlockMarks.revision();
        initGui();
    }

    private void showConfirmation() {
        heading(displayName(selected));
        addLabel(MARGIN, 53, width - 20, 16, 0xFFFF8585,
                wholeWorld ? text("confirm_world") : text("confirm_dimension", selected.dimension()));
        int column = (width - 24) / 2;
        button(MARGIN, 84, column, text("cancel"), this::back);
        button(14 + column, 84, column, text("delete"), () -> {
            if (confirmedRevision == ScopedBlockMarks.revision()) MarkDirectory.delete(selected, wholeWorld);
            else addMessage(MessageType.ERROR, "playercontrolpp.message.marks.editor_stale");
            selected = null;
            confirming = false;
            initGui();
        });
    }

    private void back() {
        if (confirming) confirming = false;
        else selected = null;
        initGui();
    }

    private void heading(String value) {
        addLabel(MARGIN, 24, width - 20, 14, 0xFF80D9FD, font.plainSubstrByWidth(value, width - 20));
    }

    private ButtonGeneric button(int x, int y, int w, String label, Runnable action) {
        String shown = font.width(label) <= w - 8 ? label : font.plainSubstrByWidth(label, w - 18) + "…";
        ButtonGeneric button = new ButtonGeneric(x, y, w, 20, shown);
        if (!label.equals(shown)) button.setHoverStrings(label);
        return addButton(button, (clicked, mouse) -> action.run());
    }
}
