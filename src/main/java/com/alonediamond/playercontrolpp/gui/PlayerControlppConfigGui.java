package com.alonediamond.playercontrolpp.gui;

import com.alonediamond.playercontrolpp.Playercontrolpp;
//#if MC >= 260000
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#else
//$$ import net.minecraft.client.gui.GuiGraphics;
//#endif

import com.alonediamond.playercontrolpp.compat.DrawCtx;
import com.alonediamond.playercontrolpp.compat.ScreenCompat;
import com.alonediamond.playercontrolpp.config.Configs;
import com.alonediamond.playercontrolpp.gui.ConfigSections.Section;
import com.alonediamond.playercontrolpp.feature.automaterial.AutoMaterialGatherer;
import com.alonediamond.playercontrolpp.integration.BaritoneIntegration;
import com.alonediamond.playercontrolpp.route.RouteManager;

import fi.dy.masa.malilib.config.IConfigBase;
import fi.dy.masa.malilib.gui.GuiConfigsBase.ConfigOptionWrapper;
import fi.dy.masa.malilib.gui.GuiConfigsBase;
import fi.dy.masa.malilib.gui.button.ButtonBase;
import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.gui.button.IButtonActionListener;
import fi.dy.masa.malilib.gui.widgets.WidgetListConfigOptions;
import fi.dy.masa.malilib.util.StringUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class PlayerControlppConfigGui extends GuiConfigsBase {

    public static final String MOD_ID = Playercontrolpp.MOD_ID;

    private static ConfigGuiTab selectedTab = ConfigGuiTab.HOTKEYS;
    private int listTop = 52;
    private boolean initialized;
    private int sectionIndex;

    public PlayerControlppConfigGui(Screen parent) {
        super(10, 98, MOD_ID, parent, "playercontrolpp.gui.title");
    }

    @Override
    public void initGui() {
        if (selectedTab.requiresBaritone() && !baritoneAvailable()) {
            selectedTab = ConfigGuiTab.HOTKEYS;
        }
        List<TabButton> tabs = layoutTabs();
        listTop = tabs.isEmpty() ? 52 : tabs.getLast().y() + 26;
        List<Section> sections = ConfigSections.forTab(selectedTab);
        List<ButtonGeneric> sectionButtons = new ArrayList<>();
        if (!sections.isEmpty()) {
            int left = 10;
            for (Section section : sections) {
                String label = section.title();
                int size = getStringWidth(label) + 14;
                if (left > 10 && left + size > width - 10) {
                    left = 10;
                    listTop += 22;
                }
                sectionButtons.add(new ButtonGeneric(left, listTop, size, 20, label));
                left += size + 3;
            }
            listTop += 24;
        }
        setListPosition(10, listTop);
        if (initialized) {
            saveCurrentList();
            reCreateListWidget();
        }
        clearOptions();
        super.initGui();
        initialized = true;

        for (TabButton tab : tabs) {
            ButtonGeneric button = new ButtonGeneric(tab.x(), tab.y(), tab.width(), 20,
                    tab.tab().getDisplayName());
            button.setEnabled(tab.tab() != selectedTab);
            addButton(button, new ButtonListener(tab.tab(), this));
        }
        for (int i = 0; i < sectionButtons.size(); i++) {
            int index = i;
            ButtonGeneric button = sectionButtons.get(i);
            button.setEnabled(index != sectionIndex);
            addButton(button, (clicked, mouse) -> {
                sectionIndex = index;
                initGui();
            });
        }
    }

    private List<TabButton> layoutTabs() {
        List<TabButton> tabs = new ArrayList<>();
        int x = 10;
        int y = 26;
        for (ConfigGuiTab tab : ConfigGuiTab.values()) {
            if (tab.requiresBaritone() && !baritoneAvailable()) {
                continue;
            }
            int width = getStringWidth(tab.getDisplayName()) + 10;
            if (x + width > this.width - 10 && x > 10) {
                x = 10;
                y += 22;
            }
            tabs.add(new TabButton(tab, x, y, width));
            x += width + 2;
        }
        return tabs;
    }

    private void saveCurrentList() {
        WidgetListConfigOptions list = getListWidget();
        list.applyPendingModifications();
        if (list.wereConfigsModified()) {
            onSettingsChanged();
            list.clearConfigsModifiedFlag();
        }
    }

    private void switchTab(ConfigGuiTab tab) {
        if (selectedTab == tab) return;
        selectedTab = tab;
        sectionIndex = 0;
        initGui();
    }

    void restartSearch() {
        saveCurrentList();
        clearOptions();
        reCreateListWidget();
        getListWidget().initGui();
    }

    @Override
    protected int getBrowserHeight() {
        return Math.max(0, this.height - listTop - 10);
    }

    @Override
    protected WidgetListConfigOptions createListWidget(int listX, int listY) {
        return new PlayerControlppConfigList(listX, listY, getBrowserWidth(), getBrowserHeight(),
                getConfigWidth(), useKeybindSearch(), this);
    }

    private record TabButton(ConfigGuiTab tab, int x, int y, int width) {}

    @Override
    public List<ConfigOptionWrapper> getConfigs() {
        if (selectedTab.requiresBaritone() && !baritoneAvailable()) {
            return Collections.emptyList();
        }
        switch (selectedTab) {
            case HOTKEYS:
                // 自动化热键在各自页面内，主要功能页保持简洁；未装 Baritone 时完全不可见。
                List<IConfigBase> hotkeyItems = new ArrayList<>();
                hotkeyItems.add(Configs.Hotkeys.OPEN_CONFIG_GUI);
                hotkeyItems.add(Configs.Hotkeys.AUTO_FORWARD);
                hotkeyItems.add(Configs.Hotkeys.QUICK_TURN);
                hotkeyItems.add(Configs.Hotkeys.RECORDING_TOGGLE);
                hotkeyItems.add(Configs.Hotkeys.AUTO_CACHE_NEARBY_CONTAINERS);
                hotkeyItems.add(Configs.Hotkeys.CACHE_SCHEMATIC_SELECTION_CONTAINERS);
                hotkeyItems.add(Configs.Hotkeys.WATER_FILL_TOGGLE);
                return ConfigOptionWrapper.createFor(hotkeyItems);
            case ROUTE_HOTKEYS:
                return ConfigOptionWrapper.createFor(
                        new ArrayList<>(RouteManager.getInstance().getRouteHotkeyList()));
            case SETTINGS:
                List<IConfigBase> settings = new ArrayList<>(Configs.Settings.OPTIONS);
                settings.removeAll(Configs.Settings.RECORDING_OPTIONS);
                settings.add(Configs.CacheNearbySettings.CONTAINER_WHITELIST);
                return ConfigOptionWrapper.createFor(settings);
            case HIGHLIGHTS:
            case GATHER:
            case CRAFTING:
            case RESTOCK:
                return ConfigOptionWrapper.createFor(ConfigSections.forTab(selectedTab).get(sectionIndex).options());
            case MARKS:
            case MATERIAL_QUEUE:
                return Collections.emptyList();
            case ROUTES:
                return Collections.emptyList();
            case RECORDING_FEATURES:
                return ConfigOptionWrapper.createFor(Configs.Settings.RECORDING_OPTIONS);
        }
        return Collections.emptyList();
    }

    //#if MC >= 260000
    @Override
    public void extractRenderState(GuiGraphicsExtractor drawContext, int mouseX, int mouseY, float delta) {
        super.extractRenderState(drawContext, mouseX, mouseY, delta);
        renderOverlay(new DrawCtx(drawContext));
    }
    //#else
    //$$ @Override
    //$$ public void render(GuiGraphics drawContext, int mouseX, int mouseY, float delta) {
    //$$     super.render(drawContext, mouseX, mouseY, delta);
    //$$     renderOverlay(new DrawCtx(drawContext));
    //$$ }
    //#endif

    /** render 里版本无关的部分：自动化页面顶部的红色警示。 */
    private void renderOverlay(DrawCtx drawContext) {
        if (selectedTab.requiresBaritone() && AutoMaterialGatherer.areAllThreeModsPresent()) {
            String warning = StringUtils.translate("playercontrolpp.gui.baritone.warning");
            int textWidth = font.width(warning);
            int x = (this.width - textWidth) / 2;
            drawContext.text(font,
                    Component.nullToEmpty(warning).copy().withStyle(ChatFormatting.RED),
                    x, 5, 0xFFFF0000,true);
        }
    }

    @Override
    protected boolean useKeybindSearch() {
        return selectedTab == ConfigGuiTab.HOTKEYS || selectedTab == ConfigGuiTab.ROUTE_HOTKEYS
                || selectedTab == ConfigGuiTab.GATHER || selectedTab == ConfigGuiTab.CRAFTING
                || selectedTab == ConfigGuiTab.RESTOCK;
    }

    public enum ConfigGuiTab {
        HOTKEYS("playercontrolpp.gui.tab.hotkeys"),
        ROUTE_HOTKEYS("playercontrolpp.gui.tab.route_hotkeys"),
        SETTINGS("playercontrolpp.gui.tab.settings"),
        ROUTES("playercontrolpp.gui.tab.routes"),
        RECORDING("playercontrolpp.gui.tab.recording"),
        RECORDING_FEATURES("playercontrolpp.gui.tab.recording_features"),
        GATHER("playercontrolpp.gui.tab.gather"),
        CRAFTING("playercontrolpp.gui.tab.crafting"),
        RESTOCK("playercontrolpp.gui.tab.restock"),
        MARKS("playercontrolpp.gui.marks.title"),
        HIGHLIGHTS("playercontrolpp.gui.tab.highlights"),
        MATERIAL_QUEUE("playercontrolpp.gui.tab.material_queue");

        private final String translationKey;

        ConfigGuiTab(String translationKey) {
            this.translationKey = translationKey;
        }

        public String getDisplayName() {
            return StringUtils.translate(translationKey);
        }

        public boolean requiresBaritone() {
            return this == GATHER || this == CRAFTING || this == RESTOCK || this == MATERIAL_QUEUE;
        }
    }

    private static boolean baritoneAvailable() {
        return BaritoneIntegration.getInstance().isLoaded();
    }

    private record ButtonListener(ConfigGuiTab tab, PlayerControlppConfigGui parent) implements IButtonActionListener {
        @Override
        public void actionPerformedWithButton(ButtonBase button, int mouseButton) {
            if (tab == ConfigGuiTab.MARKS) {
                parent.saveCurrentList();
                ScreenCompat.setScreen(Minecraft.getInstance(), new WorldMarksGui(parent));
            } else if (tab == ConfigGuiTab.ROUTES) {
                ScreenCompat.setScreen(Minecraft.getInstance(), new RouteListGui(parent));
            } else if (tab == ConfigGuiTab.RECORDING) {
                ScreenCompat.setScreen(Minecraft.getInstance(), new RecordingListGui(parent));
            } else if (tab == ConfigGuiTab.MATERIAL_QUEUE) {
                ScreenCompat.setScreen(Minecraft.getInstance(), new ManualMaterialQueueGui(parent));
            } else {
                parent.switchTab(tab);
            }
        }
    }
}
