package com.alonediamond.playercontrolpp.config;

import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.config.options.ConfigColor;
import fi.dy.masa.malilib.config.options.ConfigInteger;

/** 旧选项仍由原分类读写，显示时把它们和各类高亮的新选项编排到同一页。 */
public final class HighlightSettings {
    static final ConfigGroup GROUP = new ConfigGroup("HighlightSettings", "highlights");

    // 单目标不限制距离，保留早期版本的行为。批量高亮默认只看附近 64 格。
    public static final ConfigInteger TARGET_RANGE = radius("targetRange", 0);
    public static final ConfigInteger MARK_RANGE = radius("markRange", 64);
    public static final ConfigInteger MARK_TICKS = GROUP.integer("markTicks", 300, 0, 72000);
    public static final ConfigInteger MARK_OPACITY = opacity("markOpacity", 32);
    public static final ConfigBoolean MARK_THROUGH_WALLS = GROUP.toggle("markThroughWalls", false);
    public static final ConfigColor BLACKLIST = GROUP.color("blacklistColor", "#FF142E");
    public static final ConfigColor SUPPLY = GROUP.color("boxSupplyColor", "#47D5FF");
    public static final ConfigColor DELIVERY = GROUP.color("deliveryColor", "#70EC7A");
    public static final ConfigColor CRAFTING_TABLE = GROUP.color("craftingTableColor", "#FFB34A");
    public static final ConfigColor STONECUTTER = GROUP.color("stonecutterColor", "#BE90FF");
    public static final ConfigColor RESTOCK = GROUP.color("restockColor", "#FF7FCB");
    public static final ConfigColor INACTIVE = GROUP.color("inactiveMarkColor", "#999999");

    public static final ConfigBoolean SHOW_PENDING = GROUP.toggle("showPendingCache", true);
    public static final ConfigBoolean SHOW_OPENING = GROUP.toggle("showOpeningCache", true);
    public static final ConfigInteger CACHE_RANGE = radius("cacheRange", 64);
    public static final ConfigInteger CACHE_OPACITY = opacity("cacheOpacity", 35);
    public static final ConfigBoolean CACHE_THROUGH_WALLS = GROUP.toggle("cacheThroughWalls", false);
    public static final ConfigColor PENDING = GROUP.color("pendingCacheColor", "#59D4A4");
    public static final ConfigColor OPENING = GROUP.color("openingCacheColor", "#FFF059");
    public static final ConfigColor FAILED = GROUP.color("failedCacheColor", "#FF731A");

    public static final SecondsConfigOption MARK_SECONDS = GROUP.seconds(MARK_TICKS);

    private HighlightSettings() {}

    private static ConfigInteger opacity(String key, int percent) {
        return GROUP.integer(key, percent, 0, 100);
    }

    private static ConfigInteger radius(String key, int blocks) {
        return GROUP.integer(key, blocks, 0, 1024);
    }
}
