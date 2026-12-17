package com.alonediamond.playercontrolpp.gui;

import com.alonediamond.playercontrolpp.config.Configs.BaritoneSettings;
import com.alonediamond.playercontrolpp.config.Configs.CacheNearbySettings;
import com.alonediamond.playercontrolpp.config.Configs.Hotkeys;
import com.alonediamond.playercontrolpp.config.Configs.Restocks;
import com.alonediamond.playercontrolpp.config.Configs.Settings;
import com.alonediamond.playercontrolpp.config.HighlightSettings;
import com.alonediamond.playercontrolpp.gui.PlayerControlppConfigGui.ConfigGuiTab;
import fi.dy.masa.malilib.config.IConfigBase;
import fi.dy.masa.malilib.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/** 每项只在一个分组声明，最后的“全部”直接合并，支持跨组检索和热键筛选。 */
final class ConfigSections {
    record Section(String key, List<IConfigBase> options) {
        String title() { return StringUtils.translate("playercontrolpp.gui.group." + key); }
    }

    private static Section section(String key, IConfigBase... options) {
        return new Section(key, List.of(options));
    }

    private static List<Section> page(Section... groups) {
        List<Section> page = new ArrayList<>(List.of(groups));
        page.add(new Section("all", page.stream().flatMap(group -> group.options().stream()).toList()));
        return List.copyOf(page);
    }

    static final List<IConfigBase> HOTKEYS = List.of(
            Hotkeys.OPEN_CONFIG_GUI, Hotkeys.AUTO_FORWARD, Hotkeys.QUICK_TURN, Hotkeys.RECORDING_TOGGLE,
            Hotkeys.AUTO_CACHE_NEARBY_CONTAINERS, Hotkeys.CACHE_SCHEMATIC_SELECTION_CONTAINERS,
            Hotkeys.WATER_FILL_TOGGLE);

    static final List<IConfigBase> SETTINGS = List.of(
            Settings.TURN_ANGLE, Settings.CACHE_DELAY, Settings.WATER_FILL_SCAN_RADIUS,
            Settings.WATER_FILL_OPERATION_DELAY, Settings.PLAYBACK_POSITION_CORRECTION,
            CacheNearbySettings.CONTAINER_WHITELIST);

    static final List<IConfigBase> RECORDING = List.of(
            Settings.RECORD_MOVEMENT, Settings.RECORD_LOOK, Settings.RECORD_ATTACK, Settings.RECORD_USE,
            Settings.RECORD_DROP, Settings.RECORD_HOTBAR, Settings.RECORD_CHAT);

    private static final List<Section> GATHER = page(
            section("common", Hotkeys.BARITONE_AUTO_GATHER, BaritoneSettings.MATERIAL_LIST_SOURCE,
                    BaritoneSettings.PROTECT_GATHER_PATH, BaritoneSettings.SHULKER_BOX_PRIORITY_THRESHOLD,
                    BaritoneSettings.RECOGNIZE_MIXED_SHULKER_BOX, BaritoneSettings.ENABLE_GLOBAL_IGNORE,
                    BaritoneSettings.GLOBAL_IGNORE_LIST),
            section("storage", BaritoneSettings.AUTO_STORE_TO_SHULKER, BaritoneSettings.FETCH_EMPTY_BOXES,
                    BaritoneSettings.AUTO_DELIVER, BaritoneSettings.SHULKER_STORAGE_MODE,
                    BaritoneSettings.SHULKER_PLACE_RADIUS, BaritoneSettings.ALLOW_NUDGE_FOR_PLACEMENT,
                    BaritoneSettings.FOLLOW_SHULKER_DROP),
            section("marks", Hotkeys.MARK_BLACKLIST, Hotkeys.BLACKLIST_SELECTION,
                    Hotkeys.MARK_BOX_SUPPLY, Hotkeys.MARK_DELIVERY),
            section("timing", BaritoneSettings.CLICK_COOLDOWN, BaritoneSettings.INTRA_CONTAINER_CLICK_DELAY,
                    BaritoneSettings.CONTAINER_CLOSE_DELAY));

    private static final List<Section> CRAFTING = page(
            section("common", BaritoneSettings.RAW_MATERIAL_CRAFT_MODE, BaritoneSettings.RAW_MATERIAL_MAX_DEPTH,
                    BaritoneSettings.CRAFT_STATION_SOURCE, Hotkeys.MARK_CRAFTING_TABLE, Hotkeys.MARK_STONECUTTER),
            section("planner", BaritoneSettings.USE_SUPPLY_SOLVER, BaritoneSettings.SOLVE_WHOLE_LIST,
                    BaritoneSettings.SOLVER_WHOLE_WAIT_SECONDS, BaritoneSettings.SOLVER_PREFER_FINISHED,
                    BaritoneSettings.SOLVER_FEWEST_OPERATIONS, BaritoneSettings.SOLVER_PREFER_KEEPING,
                    BaritoneSettings.SOLVER_STOCK_FLOORS),
            section("mining", BaritoneSettings.MINING_SEARCH_RADIUS, BaritoneSettings.MINING_STALL_SECONDS,
                    BaritoneSettings.MINING_ATTEMPT_SECONDS),
            section("advanced", BaritoneSettings.SOLVER_WINDOW_NODES, BaritoneSettings.SOLVER_WINDOW_MILLIS,
                    BaritoneSettings.SOLVER_PLACEMENT_LIMIT));

    private static final List<Section> RESTOCK = page(
            section("restock", Hotkeys.ONE_CLICK_BUILD_RESTOCK, Restocks.RESTOCK_CONTAINER_SOURCE,
                    Hotkeys.MARK_CONTAINER, Restocks.RESTOCK_CONTAINER_MAX_DISTANCE, Restocks.RESTOCK_STACKS_PER_ITEM,
                    Restocks.RESTOCK_SHULKER_MODE),
            section("building", Restocks.BUILD_MATCH_MODE, Restocks.BUILD_LAYER_MODE, Restocks.DEFER_UNSUPPORTED,
                    Restocks.BUILD_LAYER_STABLE_SECONDS));

    private static final List<Section> HIGHLIGHTS = page(
            section("target", BaritoneSettings.GATHER_TARGET_HIGHLIGHT, BaritoneSettings.GATHER_TARGET_COLOR,
                    BaritoneSettings.GATHER_TARGET_OPACITY, BaritoneSettings.TARGET_LINGER_SECONDS,
                    HighlightSettings.TARGET_RANGE, BaritoneSettings.HIGHLIGHT_THROUGH_WALLS),
            section("preview", BaritoneSettings.HIGHLIGHT_BLACKLIST, HighlightSettings.MARK_SECONDS,
                    HighlightSettings.MARK_RANGE, HighlightSettings.MARK_OPACITY, HighlightSettings.MARK_THROUGH_WALLS,
                    HighlightSettings.BLACKLIST, HighlightSettings.SUPPLY, HighlightSettings.DELIVERY,
                    HighlightSettings.CRAFTING_TABLE, HighlightSettings.STONECUTTER, HighlightSettings.RESTOCK,
                    HighlightSettings.INACTIVE),
            section("cache", HighlightSettings.SHOW_PENDING, HighlightSettings.SHOW_OPENING,
                    CacheNearbySettings.UNCACHED_HIGHLIGHT_SECONDS, HighlightSettings.CACHE_RANGE,
                    HighlightSettings.CACHE_OPACITY, HighlightSettings.CACHE_THROUGH_WALLS,
                    HighlightSettings.PENDING, HighlightSettings.OPENING, HighlightSettings.FAILED));

    static List<Section> forTab(ConfigGuiTab tab) {
        return switch (tab) {
            case GATHER -> GATHER;
            case CRAFTING -> CRAFTING;
            case RESTOCK -> RESTOCK;
            case HIGHLIGHTS -> HIGHLIGHTS;
            default -> List.of();
        };
    }

    private ConfigSections() {}
}
