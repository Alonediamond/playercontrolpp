package com.alonediamond.playercontrolpp.config;

import com.alonediamond.playercontrolpp.Playercontrolpp;
import com.google.common.collect.ImmutableList;
import com.google.gson.JsonObject;
import fi.dy.masa.malilib.config.ConfigUtils;
import fi.dy.masa.malilib.config.IConfigBase;
import fi.dy.masa.malilib.config.IConfigOptionListEntry;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.config.options.ConfigColor;
import fi.dy.masa.malilib.config.options.ConfigInteger;
import fi.dy.masa.malilib.config.options.ConfigOptionList;
import fi.dy.masa.malilib.config.options.ConfigStringList;

import java.util.ArrayList;
import java.util.List;

/** 每个磁盘分类独立收集声明。界面可以跨分类排版，读写始终使用同一批原始选项。 */
final class ConfigGroup {
    private final String category;
    private final String prefix;
    private final List<IConfigBase> options = new ArrayList<>();

    ConfigGroup(String category, String translations) {
        this.category = category;
        this.prefix = Playercontrolpp.MOD_ID + ".config." + translations;
    }

    ConfigBoolean toggle(String name, boolean value) {
        return add(new ConfigBoolean(name, value).apply(prefix));
    }

    ConfigInteger integer(String name, int value, int min, int max) {
        return add(new ConfigInteger(name, value, min, max, false).apply(prefix));
    }

    ConfigOptionList choice(String name, IConfigOptionListEntry value) {
        return add(new ConfigOptionList(name, value).apply(prefix));
    }

    ConfigStringList strings(String name) {
        return strings(name, ImmutableList.of());
    }

    ConfigStringList strings(String name, ImmutableList<String> defaults) {
        return add(new ConfigStringList(name, defaults).apply(prefix));
    }

    ConfigColor color(String name, String value) {
        return add(new ConfigColor(name, value).apply(prefix));
    }

    // 秒数仅用于编辑，加入磁盘列表会覆盖原来的整数 tick。
    SecondsConfigOption seconds(ConfigInteger ticks) {
        return SecondsConfigOption.forTicks(ticks, prefix);
    }

    private <T extends IConfigBase> T add(T option) {
        for (IConfigBase existing : options) {
            if (existing.getName().equals(option.getName())) {
                throw new IllegalStateException("Duplicate config " + category + "." + option.getName());
            }
        }
        options.add(option);
        return option;
    }

    void read(JsonObject root) {
        ConfigUtils.readConfigBase(root, category, options);
    }

    void write(JsonObject root) {
        ConfigUtils.writeConfigBase(root, category, options);
    }
}
