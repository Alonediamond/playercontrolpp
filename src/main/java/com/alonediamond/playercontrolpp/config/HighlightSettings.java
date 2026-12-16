package com.alonediamond.playercontrolpp.config;

import com.alonediamond.playercontrolpp.Playercontrolpp;
import fi.dy.masa.malilib.config.IConfigBase;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.config.options.ConfigColor;
import fi.dy.masa.malilib.config.options.ConfigInteger;

import java.util.List;

/** 旧选项仍由原分类读写，显示时把它们和各类高亮的新选项编排到同一页。 */
public final class HighlightSettings {
    private static final String KEY = Playercontrolpp.MOD_ID + ".config.highlights";

    // 单目标不限制距离，保留早期版本的行为。批量高亮默认只看附近 64 格。
    public static final ConfigInteger TARGET_RANGE = radius("targetRange", 0);
    public static final ConfigInteger MARK_RANGE = radius("markRange", 64);
    public static final ConfigInteger MARK_TICKS = new ConfigInteger("markTicks", 300, 0, 72000, false).apply(KEY);
    public static final ConfigInteger MARK_OPACITY = opacity("markOpacity", 32);
    public static final ConfigBoolean MARK_THROUGH_WALLS = new ConfigBoolean("markThroughWalls", false).apply(KEY);
    public static final ConfigColor BLACKLIST = color("blacklistColor", "#FF142E");
    public static final ConfigColor SUPPLY = color("boxSupplyColor", "#47D5FF");
    public static final ConfigColor DELIVERY = color("deliveryColor", "#70EC7A");
    public static final ConfigColor CRAFTING_TABLE = color("craftingTableColor", "#FFB34A");
    public static final ConfigColor STONECUTTER = color("stonecutterColor", "#BE90FF");
    public static final ConfigColor RESTOCK = color("restockColor", "#FF7FCB");
    public static final ConfigColor INACTIVE = color("inactiveMarkColor", "#999999");

    public static final ConfigBoolean SHOW_PENDING = new ConfigBoolean("showPendingCache", true).apply(KEY);
    public static final ConfigBoolean SHOW_OPENING = new ConfigBoolean("showOpeningCache", true).apply(KEY);
    public static final ConfigInteger CACHE_RANGE = radius("cacheRange", 64);
    public static final ConfigInteger CACHE_OPACITY = opacity("cacheOpacity", 35);
    public static final ConfigBoolean CACHE_THROUGH_WALLS = new ConfigBoolean("cacheThroughWalls", false).apply(KEY);
    public static final ConfigColor PENDING = color("pendingCacheColor", "#59D4A4");
    public static final ConfigColor OPENING = color("openingCacheColor", "#FFF059");
    public static final ConfigColor FAILED = color("failedCacheColor", "#FF731A");

    public static final List<IConfigBase> OPTIONS = List.of(
            TARGET_RANGE, MARK_RANGE, MARK_TICKS, MARK_OPACITY, MARK_THROUGH_WALLS,
            BLACKLIST, SUPPLY, DELIVERY, CRAFTING_TABLE, STONECUTTER, RESTOCK, INACTIVE,
            SHOW_PENDING, SHOW_OPENING, CACHE_RANGE, CACHE_OPACITY, CACHE_THROUGH_WALLS,
            PENDING, OPENING, FAILED);

    public static final SecondsConfigOption MARK_SECONDS = SecondsConfigOption.forTicks(MARK_TICKS, KEY);

    private HighlightSettings() {}

    private static ConfigColor color(String key, String value) {
        return new ConfigColor(key, value).apply(KEY);
    }

    private static ConfigInteger opacity(String key, int percent) {
        return new ConfigInteger(key, percent, 0, 100, false).apply(KEY);
    }

    private static ConfigInteger radius(String key, int blocks) {
        return new ConfigInteger(key, blocks, 0, 1024, false).apply(KEY);
    }
}
